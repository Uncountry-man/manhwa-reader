package com.rungo.manhwa.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings as AndroidSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Komi VIP: 3 planos pagos via Pix, sem servidor.
 *
 * Fluxo: o app gera um Pix "copia e cola" com o valor do plano e um código de pedido
 * → o usuário paga e manda o comprovante → o desenvolvedor confere no banco e roda
 * `tools/vip.py` → o script gera um **código de ativação** assinado (ECDSA P-256) preso ao
 * ID deste aparelho → o usuário cola o código e o app confere a assinatura com a chave
 * pública abaixo. Sem a chave privada (`vip-key.pem`, fora do git) ninguém gera códigos.
 */
enum class VipTier(val level: Int, val label: String, val monthlyCents: Int, val yearlyCents: Int) {
    PLUS(1, "Plus", 390, 3_900),
    PRO(2, "Pro", 790, 7_900),
    ULTRA(3, "Ultra", 1_490, 14_900);

    fun priceCents(yearly: Boolean) = if (yearly) yearlyCents else monthlyCents

    companion object {
        fun of(level: Int) = entries.firstOrNull { it.level == level }
    }
}

/** O que cada nível libera. Ler, buscar, fontes e Feed continuam grátis para sempre. */
object VipLimits {
    /** Capítulos baixados (contando os da fila). */
    fun maxDownloads(level: Int) = when (level) {
        0 -> 20
        1 -> 150
        else -> Int.MAX_VALUE
    }

    /** Categorias na Biblioteca. */
    fun maxCategories(level: Int) = when (level) {
        0 -> 3
        1 -> 10
        else -> Int.MAX_VALUE
    }

    /** Paletas grátis; as demais pedem Plus. */
    val FREE_PALETTES = setOf("dynamic", "purple")
    const val PALETTES = 1
    const val MIGRATE = 2
    const val AMOLED = 3
    const val APP_ICONS = 3
}

/** Pix "copia e cola" (BR Code estático do Banco Central, padrão EMV + CRC16). */
object PixCode {
    const val KEY = "netofilho1314@gmail.com"
    private const val NAME = "RunGo Studios"
    private const val CITY = "BRASIL"

    fun build(amountCents: Int, txid: String): String {
        fun f(id: String, v: String) = id + "%02d".format(v.length) + v
        val account = f("00", "br.gov.bcb.pix") + f("01", KEY)
        val amount = "%d.%02d".format(amountCents / 100, amountCents % 100)
        val body = f("00", "01") + f("26", account) + f("52", "0000") + f("53", "986") +
            f("54", amount) + f("58", "BR") + f("59", NAME.take(25)) + f("60", CITY.take(15)) +
            f("62", f("05", txid.filter { it.isLetterOrDigit() }.take(25))) + "6304"
        return body + crc16(body)
    }

    private fun crc16(s: String): String {
        var crc = 0xFFFF
        for (b in s.toByteArray(Charsets.UTF_8)) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
        }
        return "%04X".format(crc and 0xFFFF)
    }
}

class Vip(private val context: Context) {
    private val prefs = context.getSharedPreferences("vip", Context.MODE_PRIVATE)

    /** Licença ativa (já conferida: assinatura, aparelho e validade). */
    data class License(val tier: VipTier, val expiresAt: Long?, val code: String)

    /** Pedido aguardando pagamento (para mostrar o mesmo Pix ao reabrir). */
    data class Order(val id: String, val tier: VipTier, val yearly: Boolean, val createdAt: Long) {
        val cents get() = tier.priceCents(yearly)
        val txid get() = "KOMI$id"
        val pix get() = PixCode.build(cents, txid)
    }

    /** ID curto deste aparelho (vai no pedido; o código de ativação só vale nele). */
    val deviceId: String by lazy {
        @SuppressLint("HardwareIds")
        val raw = AndroidSettings.Secure.getString(context.contentResolver, AndroidSettings.Secure.ANDROID_ID) ?: "sem-id"
        val h = MessageDigest.getInstance("SHA-256").digest("komi-vip:$raw".toByteArray())
        h.take(4).joinToString("") { "%02X".format(it) }.let { it.take(4) + "-" + it.drop(4) }
    }

    private val _license = MutableStateFlow(load())
    val license: StateFlow<License?> = _license.asStateFlow()

    /**
     * Lançamento: Ultra liberado para todo mundo enquanto o VIP não estiver valendo.
     * Controlado por `docs/vip.json` no site (`"ultraForAll": true/false`), lido a cada
     * abertura do app; sem internet vale o último valor lido (padrão: liberado).
     */
    private val _promo = MutableStateFlow(prefs.getBoolean("ultraForAll", true))
    val promo: StateFlow<Boolean> = _promo.asStateFlow()

    /** Busca o interruptor no site. Chamar fora da thread principal. */
    fun syncPromo(client: okhttp3.OkHttpClient) {
        runCatching {
            val req = okhttp3.Request.Builder().url(PROMO_URL).cacheControl(okhttp3.CacheControl.FORCE_NETWORK).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                val on = org.json.JSONObject(resp.body.string()).optBoolean("ultraForAll", true)
                prefs.edit().putBoolean("ultraForAll", on).apply()
                _promo.value = on
            }
        }
    }

    /** Nível atual: 0 = grátis, 1 = Plus, 2 = Pro, 3 = Ultra. */
    val level: Int get() = if (_promo.value) VipTier.ULTRA.level else refresh()?.tier?.level ?: 0

    fun has(minLevel: Int) = level >= minLevel

    /** Confere a validade de novo (o plano pode ter vencido com o app aberto). */
    fun refresh(): License? {
        val l = _license.value ?: return null
        if (l.expiresAt != null && now() > l.expiresAt) {
            _license.value = null
            return null
        }
        return l
    }

    // ---------- pedido ----------

    private val _order = MutableStateFlow(loadOrder())
    val order: StateFlow<Order?> = _order.asStateFlow()

    fun newOrder(tier: VipTier, yearly: Boolean): Order {
        _order.value?.takeIf { it.tier == tier && it.yearly == yearly }?.let { return it }
        val alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        val rnd = java.security.SecureRandom()
        val id = (1..6).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        val o = Order(id, tier, yearly, System.currentTimeMillis())
        prefs.edit().putString("orderId", o.id).putInt("orderTier", tier.level)
            .putBoolean("orderYearly", yearly).putLong("orderAt", o.createdAt).apply()
        _order.value = o
        return o
    }

    private fun loadOrder(): Order? {
        val id = prefs.getString("orderId", null) ?: return null
        val tier = VipTier.of(prefs.getInt("orderTier", 0)) ?: return null
        return Order(id, tier, prefs.getBoolean("orderYearly", false), prefs.getLong("orderAt", 0))
    }

    /** Texto pronto para mandar junto com o comprovante. */
    fun proofMessage(o: Order) = buildString {
        append("Olá! Paguei o Komi ${o.tier.label} ${if (o.yearly) "anual" else "mensal"} ")
        append("(${formatBrl(o.cents)}) via Pix.\n")
        append("Pedido: ${o.id}\n")
        append("ID do aparelho: $deviceId\n")
        append("Segue o comprovante.")
    }

    // ---------- ativação ----------

    enum class Result { OK, INVALID, OTHER_DEVICE, EXPIRED }

    fun activate(input: String): Result {
        val parsed = parse(input) ?: return Result.INVALID
        if (parsed.device != deviceId.replace("-", "")) return Result.OTHER_DEVICE
        if (parsed.expiresAt != null && now() > parsed.expiresAt) return Result.EXPIRED
        prefs.edit().putString("code", parsed.code).remove("orderId").apply()
        _order.value = null
        _license.value = License(parsed.tier, parsed.expiresAt, parsed.code)
        return Result.OK
    }

    fun deactivate() {
        prefs.edit().remove("code").apply()
        _license.value = null
    }

    private fun load(): License? {
        val code = prefs.getString("code", null) ?: return null
        val p = parse(code) ?: return null
        if (p.device != deviceId.replace("-", "")) return null
        if (p.expiresAt != null && now() > p.expiresAt) return null
        return License(p.tier, p.expiresAt, p.code)
    }

    private class Parsed(val tier: VipTier, val expiresAt: Long?, val device: String, val code: String)

    /**
     * Código = "KOMI-" + base32( payload[10] + assinatura[64] ).
     * payload: versão(1) · nível(1) · validade em dias desde 01/01/2026 (2; FFFF = vitalício)
     *          · ID do aparelho (4) · série (2)
     */
    private fun parse(input: String): Parsed? = runCatching {
        val clean = input.uppercase().replace(Regex("[^A-Z2-7]"), "").removePrefix("KOMI")
        val bytes = base32Decode(clean)
        if (bytes.size != 74 || bytes[0].toInt() != 1) return null
        val payload = bytes.copyOfRange(0, 10)
        val sig = bytes.copyOfRange(10, 74)
        val verifier = Signature.getInstance("SHA256withECDSA")
        verifier.initVerify(PUBLIC_KEY)
        verifier.update(payload)
        if (!verifier.verify(rawToDer(sig))) return null
        val tier = VipTier.of(payload[1].toInt()) ?: return null
        val days = ((payload[2].toInt() and 0xFF) shl 8) or (payload[3].toInt() and 0xFF)
        val expires = if (days == 0xFFFF) null else EPOCH + days * DAY + DAY - 1
        val device = payload.copyOfRange(4, 8).joinToString("") { "%02X".format(it) }
        Parsed(tier, expires, device, "KOMI-$clean")
    }.getOrNull()

    /** Relógio que não volta: atrasar a hora do celular não estende o plano. */
    private fun now(): Long {
        val t = System.currentTimeMillis()
        val seen = prefs.getLong("seen", 0)
        if (t > seen) prefs.edit().putLong("seen", t).apply()
        return maxOf(t, seen)
    }

    companion object {
        private const val DAY = 86_400_000L
        private const val PROMO_URL = "https://uncountry-man.github.io/manhwa-reader/vip.json"
        /** 01/01/2026 00:00 em Brasília (UTC-3). */
        private const val EPOCH = 1_767_236_400_000L

        private val PUBLIC_KEY by lazy {
            val der = Base64.getDecoder().decode(
                "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE2g4YCBcdSp/THEnjoeY3zzrNY2XD1qXFaA3Rdgd3T/BO6c0nyTANKbcesB/L30ng7RjgR9j3C9xwD/UUovggMQ==",
            )
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der))
        }

        private fun base32Decode(s: String): ByteArray {
            val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
            val out = java.io.ByteArrayOutputStream()
            var buf = 0
            var bits = 0
            for (c in s) {
                val v = alphabet.indexOf(c)
                require(v >= 0)
                buf = (buf shl 5) or v
                bits += 5
                if (bits >= 8) {
                    out.write((buf shr (bits - 8)) and 0xFF)
                    bits -= 8
                }
            }
            return out.toByteArray()
        }

        /** Assinatura crua r||s (64 bytes) → DER, que é o que o Java espera. */
        private fun rawToDer(raw: ByteArray): ByteArray {
            fun int(b: ByteArray): ByteArray {
                val v = BigInteger(1, b).toByteArray()
                return byteArrayOf(0x02, v.size.toByte()) + v
            }
            val body = int(raw.copyOfRange(0, 32)) + int(raw.copyOfRange(32, 64))
            return byteArrayOf(0x30, body.size.toByte()) + body
        }

        fun formatBrl(cents: Int) = "R$\u00A0%d,%02d".format(cents / 100, cents % 100)
    }
}
