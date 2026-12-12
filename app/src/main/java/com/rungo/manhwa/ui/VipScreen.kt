package com.rungo.manhwa.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.rungo.manhwa.App
import com.rungo.manhwa.data.AppIconChoice
import com.rungo.manhwa.data.PixCode
import com.rungo.manhwa.data.VipLimits
import com.rungo.manhwa.data.VipTier
import com.rungo.manhwa.data.Vip as VipStore

/** O que cada plano dá (cada um inclui o anterior). */
private fun perks(t: VipTier): List<String> = when (t) {
    VipTier.PLUS -> listOf(
        "Todas as paletas de cores",
        "Até 150 capítulos baixados",
        "Até 10 categorias na Biblioteca",
    )
    VipTier.PRO -> listOf(
        "Tudo do Plus",
        "Downloads ilimitados",
        "Categorias ilimitadas",
        "Migrar obra para outra fonte",
    )
    VipTier.ULTRA -> listOf(
        "Tudo do Pro",
        "Ícones do app: Dourado e Noite",
        "Modo escuro AMOLED (preto puro)",
        "Apoio direto ao desenvolvimento",
    )
}

private fun formatDate(ms: Long) = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("pt", "BR")).format(java.util.Date(ms))

private fun copy(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13+ já mostra um aviso próprio ao copiar
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(ctx, "$label copiado", Toast.LENGTH_SHORT).show()
    }
}

/** Tela de planos do Komi VIP. */
@Composable
fun VipScreen() {
    val nav = LocalNav.current
    val vip = App.instance.vip
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val license by vip.license.collectAsState()
    var yearly by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf(license?.tier?.takeIf { it != VipTier.ULTRA }?.let { VipTier.of(it.level + 1) } ?: VipTier.PRO) }
    var checkout by remember { mutableStateOf<VipStore.Order?>(null) }
    var activating by remember { mutableStateOf(false) }

    checkout?.let { o ->
        CheckoutSheet(o, onDismiss = { checkout = null }, onHaveCode = { checkout = null; activating = true })
    }
    if (activating) ActivateDialog(onDismiss = { activating = false })

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text("Komi VIP", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(start = 4.dp))
        }
    Column(
        Modifier
            .fillMaxSize()
            .pane()
            .verticalScroll(rememberScrollState())
            .centeredMaxWidth()
            .navigationBarsPadding()
            .padding(top = 16.dp, bottom = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MorphIcon(
                listOf(MaterialShapes.Cookie9Sided, MaterialShapes.SoftBurst, MaterialShapes.Clover8Leaf, MaterialShapes.Sunny),
                Icons.Default.Star,
                132.dp,
                stepMs = 1800,
            )
            Spacer(Modifier.height(16.dp))
            Text("Komi VIP", style = MaterialTheme.typography.displaySmallEmphasized, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "Ler continua grátis para sempre. O VIP deixa o app do seu jeito e ajuda o Komi a continuar vivo.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }

        val promo by vip.promo.collectAsState()
        if (promo) {
            Column(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.tertiaryContainer)
                    .padding(20.dp),
            ) {
                Text(
                    "Presente de lançamento 🎁",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Por enquanto, tudo do Komi Ultra está liberado para todo mundo, de graça. Quando o VIP começar a valer, os planos abaixo passam a ser pagos e você recebe um aviso.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        } else license?.let { l ->
            Row(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.onPrimary) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Você é Komi ${l.tier.label}",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        l.expiresAt?.let { "Válido até ${formatDate(it)}" } ?: "Vitalício",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        } ?: Spacer(Modifier.height(20.dp))

        Column(Modifier.padding(horizontal = 16.dp)) {
            ConnectedToggleGroup(
                options = listOf("Mensal", "Anual · 2 meses grátis"),
                selected = yearly,
                onSelect = { yearly = it },
            )
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                VipTier.entries.forEach { t ->
                    PlanCard(
                        tier = t,
                        yearly = yearly == 1,
                        selected = t == chosen,
                        current = license?.tier == t,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            chosen = t
                        },
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val price = VipStore.formatBrl(chosen.priceCents(yearly == 1)) + if (yearly == 1) "/ano" else "/mês"
            if (!promo) Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    checkout = vip.newOrder(chosen, yearly == 1)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    (if (license?.tier == chosen) "Renovar" else "Assinar") + " ${chosen.label} · $price",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            TextButton(onClick = { activating = true }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text("Já tenho um código de ativação")
            }
        }

        FreeCard()

        VipFaq(vip.deviceId, onCopyId = { copy(ctx, "ID do aparelho", vip.deviceId) })
    }
    }
}

@Composable
private fun PlanCard(tier: VipTier, yearly: Boolean, selected: Boolean, current: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        label = "plan",
    )
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(bg)
            .border(
                BorderStroke(2.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
                RoundedCornerShape(28.dp),
            )
            .clickable(onClick = onClick)
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Komi ${tier.label}", style = MaterialTheme.typography.titleLargeEmphasized, color = fg, modifier = Modifier.weight(1f))
            when {
                current -> VipPill("Seu plano", MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.onTertiary)
                tier == VipTier.PRO -> VipPill("Mais escolhido", MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(VipStore.formatBrl(tier.priceCents(yearly)), style = MaterialTheme.typography.headlineMediumEmphasized, color = fg)
            Text(
                if (yearly) " /ano" else " /mês",
                style = MaterialTheme.typography.bodyLarge,
                color = fg.copy(alpha = 0.75f),
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        if (yearly) {
            Text(
                "≈ ${VipStore.formatBrl(tier.yearlyCents / 12)} por mês",
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.75f),
            )
        }
        Spacer(Modifier.height(12.dp))
        perks(tier).forEach { p ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(p, style = MaterialTheme.typography.bodyMedium, color = fg)
            }
        }
    }
}

@Composable
private fun VipPill(text: String, bg: Color, fg: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = fg,
        modifier = Modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun FreeCard() {
    Text(
        "Sempre grátis",
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 28.dp, top = 24.dp, bottom = 8.dp),
    )
    val rows = listOf(
        "Ler todas as obras, de todas as fontes",
        "Busca, Início e Feed sem limite",
        "Biblioteca, histórico e backup",
        "20 capítulos baixados e 3 categorias",
    )
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        rows.forEachIndexed { i, r ->
            Row(
                Modifier.fillMaxWidth().clip(groupShape(i, rows.size)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(14.dp))
                Text(r, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun VipFaq(deviceId: String, onCopyId: () -> Unit) {
    Text(
        "Dúvidas",
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 28.dp, top = 24.dp, bottom = 8.dp),
    )
    val faq = listOf(
        "Como funciona o pagamento?" to "Você paga por Pix (QR Code ou copia e cola) e manda o comprovante. Em até 24 horas chega um código de ativação: é só colar aqui.",
        "Renova sozinho?" to "Não. Pix não cobra de novo sozinho. Quando o plano vencer, o app volta ao grátis e você renova quando quiser.",
        "Troquei de celular" to "O código vale para um aparelho. Mande o novo ID do aparelho junto com o comprovante antigo e enviamos um código novo.",
    )
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        faq.forEachIndexed { i, (q, a) ->
            Column(
                Modifier.fillMaxWidth().clip(groupShape(i, faq.size)).background(MaterialTheme.colorScheme.surfaceContainer).padding(16.dp),
            ) {
                Text(q, style = MaterialTheme.typography.bodyLargeEmphasized)
                Spacer(Modifier.height(2.dp))
                Text(a, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Text(
        "ID do aparelho: $deviceId (toque para copiar)",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp).clickable(onClick = onCopyId).padding(8.dp),
    )
}

/** QR Code do Pix (preto no branco, sem suavizar os quadradinhos). */
private fun qrBitmap(text: String): ImageBitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1))
    val bmp = android.graphics.Bitmap.createBitmap(m.width, m.height, android.graphics.Bitmap.Config.ARGB_8888)
    for (x in 0 until m.width) for (y in 0 until m.height) {
        bmp.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
    return bmp.asImageBitmap()
}

/** Pagamento: QR/copia e cola → comprovante → código. */
@Composable
private fun CheckoutSheet(order: VipStore.Order, onDismiss: () -> Unit, onHaveCode: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val vip = App.instance.vip
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val qr = remember(order.pix) { qrBitmap(order.pix) }
    var copied by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Pagar com Pix", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                "Komi ${order.tier.label} ${if (order.yearly) "anual" else "mensal"} · ${VipStore.formatBrl(order.cents)}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Step(1, "Pague com o app do seu banco")
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.size(232.dp).clip(RoundedCornerShape(28.dp)).background(Color.White).padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(qr, "QR Code do Pix", Modifier.fillMaxSize(), filterQuality = FilterQuality.None)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    copy(ctx, "Pix copia e cola", order.pix)
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    copied = true
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shapes = ButtonDefaults.shapes(),
            ) {
                AnimatedContent(copied, label = "copied") { done ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (done) Icons.Default.Check else CopyIcon, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (done) "Copiado! Cole no app do banco" else "Copiar Pix copia e cola", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Text(
                "Pedido ${order.id} · ID do aparelho ${vip.deviceId}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )

            Spacer(Modifier.height(24.dp))
            Step(2, "Envie o comprovante")
            Text(
                "Com o pedido e o ID do aparelho. O código de ativação chega em até 24 horas.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
                            putExtra(Intent.EXTRA_EMAIL, arrayOf(PixCode.KEY))
                            putExtra(Intent.EXTRA_SUBJECT, "Komi VIP · pedido ${order.id}")
                            putExtra(Intent.EXTRA_TEXT, vip.proofMessage(order))
                        }
                        runCatching { ctx.startActivity(i) }.onFailure {
                            copy(ctx, "Mensagem", vip.proofMessage(order))
                            Toast.makeText(ctx, "Sem app de e-mail. Mensagem copiada: envie para ${PixCode.KEY}", Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Default.Email, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Por e-mail")
                }
                OutlinedButton(
                    onClick = { copy(ctx, "Mensagem", vip.proofMessage(order)) },
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) {
                    Icon(CopyIcon, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Copiar texto")
                }
            }

            Spacer(Modifier.height(24.dp))
            Step(3, "Cole o código de ativação")
            TextButton(onClick = onHaveCode, modifier = Modifier.padding(top = 4.dp)) { Text("Já recebi o código") }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(28.dp).clip(MaterialShapes.Cookie6Sided.toShape()).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { Text("$n", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary) }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Colar e conferir o código de ativação. */
@Composable
fun ActivateDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val vip = App.instance.vip
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf<VipTier?>(null) }
    done?.let { t ->
        AlertDialog(
            onDismissRequest = onDismiss,
            icon = { MorphIcon(listOf(MaterialShapes.SoftBurst, MaterialShapes.Cookie9Sided), Icons.Default.Star, 72.dp, stepMs = 900) },
            title = { Text("Bem-vindo ao Komi ${t.label}!", textAlign = TextAlign.Center) },
            text = {
                Text(
                    vip.license.value?.expiresAt?.let { "Seu plano vale até ${formatDate(it)}. Obrigado por apoiar o Komi!" }
                        ?: "Plano vitalício. Obrigado por apoiar o Komi!",
                    textAlign = TextAlign.Center,
                )
            },
            confirmButton = { Button(onClick = onDismiss) { Text("Aproveitar") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Código de ativação") },
        text = {
            Column {
                Text(
                    "Cole o código que você recebeu (começa com KOMI-).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it; error = null },
                    placeholder = { Text("KOMI-…") },
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.let { code = it.trim(); error = null }
                }) { Text("Colar") }
            }
        },
        confirmButton = {
            Button(enabled = code.isNotBlank(), onClick = {
                when (vip.activate(code)) {
                    VipStore.Result.OK -> {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        done = vip.license.value?.tier
                    }
                    VipStore.Result.INVALID -> error = "Código inválido. Confira se copiou ele inteiro."
                    VipStore.Result.OTHER_DEVICE -> error = "Este código é de outro aparelho. O ID deste é ${vip.deviceId}."
                    VipStore.Result.EXPIRED -> error = "Este código já venceu."
                }
                if (error != null) haptic.performHapticFeedback(HapticFeedbackType.Reject)
            }) { Text("Ativar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Aviso de recurso VIP, com atalho para os planos. */
@Composable
fun VipRequiredDialog(minLevel: Int, title: String, text: String, onDismiss: () -> Unit) {
    val nav = LocalNav.current
    val tier = VipTier.of(minLevel) ?: VipTier.PLUS
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                Modifier.size(56.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        },
        title = { Text(title, textAlign = TextAlign.Center) },
        text = {
            Text(
                "$text\n\nDisponível a partir do Komi ${tier.label} (${VipStore.formatBrl(tier.monthlyCents)}/mês).",
                textAlign = TextAlign.Center,
            )
        },
        confirmButton = {
            Button(onClick = {
                onDismiss()
                nav.push(Screen.VipPlans())
            }) { Text("Ver planos") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Agora não") } },
    )
}

/** Pedido de aviso VIP (estado de tela). */
data class VipNeed(val minLevel: Int, val title: String, val text: String)

/** Cartão de destaque do VIP no topo de "Mais". */
@Composable
fun VipBanner(onClick: () -> Unit) {
    val license by App.instance.vip.license.collectAsState()
    val promo by App.instance.vip.promo.collectAsState()
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            val l = license
            Text(
                when {
                    promo -> "Komi Ultra liberado"
                    l != null -> "Komi ${l.tier.label}"
                    else -> "Komi VIP"
                },
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                when {
                    promo -> "Presente de lançamento: tudo do Ultra grátis por tempo limitado"
                    l == null -> "Paletas, downloads ilimitados, ícones e mais. A partir de ${VipStore.formatBrl(VipTier.PLUS.monthlyCents)}/mês"
                    l.expiresAt == null -> "Vitalício · obrigado pelo apoio!"
                    else -> "Ativo até ${formatDate(l.expiresAt)} · ver planos"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** Escolha do ícone do app (Komi Ultra). */
@Composable
fun AppIconPicker(locked: Boolean, onLocked: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val settings = App.instance.settings
    val current by settings.appIcon.collectAsState()
    // trocar o alias do launcher fecha o app (é o Android): avisa antes
    var pending by remember { mutableStateOf<AppIconChoice?>(null) }
    pending?.let { c ->
        AlertDialog(
            onDismissRequest = { pending = null },
            icon = {
                Box(Modifier.size(64.dp).clip(CircleShape).background(Color(c.bgColor)), contentAlignment = Alignment.Center) {
                    Image(painterResource(c.fg), null, Modifier.size(84.dp))
                }
            },
            title = { Text("Usar o ícone ${c.label}?") },
            text = { Text("O Komi vai fechar para o Android trocar o ícone. É só abrir de novo pela tela inicial.") },
            confirmButton = {
                Button(onClick = {
                    pending = null
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    settings.setAppIconPref(c.id)
                    AppIconChoice.apply(ctx, c)
                }) { Text("Trocar") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancelar") } },
        )
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppIconChoice.entries.forEach { c ->
            val selected = c.id == current
            Column(
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable {
                        if (selected) return@clickable
                        if (locked && c != AppIconChoice.DEFAULT) {
                            onLocked()
                            return@clickable
                        }
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        pending = c
                    }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(60.dp)
                        .border(
                            BorderStroke(3.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
                            CircleShape,
                        )
                        .padding(4.dp)
                        .clip(CircleShape)
                        .background(Color(c.bgColor)),
                    contentAlignment = Alignment.Center,
                ) {
                    // camada da frente do ícone adaptativo (108dp com área útil de 72dp)
                    Image(painterResource(c.fg), c.label, Modifier.size(78.dp))
                    if (locked && c != AppIconChoice.DEFAULT) {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Lock, null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                Text(
                    c.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** Nível VIP atual como estado de Compose (atualiza ao ativar/vencer). */
@Composable
fun vipLevel(): Int {
    val l by App.instance.vip.license.collectAsState()
    val promo by App.instance.vip.promo.collectAsState()
    return if (promo) VipTier.ULTRA.level else l?.tier?.level ?: 0
}

/** Atalho usado nas telas: limites atuais. */
object VipCheck {
    fun downloadsLeft(): Int {
        val d = App.instance.downloads
        val used = d.downloaded.value.values.sumOf { it.size } + d.queue.value.size
        val max = VipLimits.maxDownloads(App.instance.vip.level)
        return if (max == Int.MAX_VALUE) Int.MAX_VALUE else (max - used).coerceAtLeast(0)
    }

    fun canAddCategory(): Boolean =
        App.instance.library.categories.value.size < VipLimits.maxCategories(App.instance.vip.level)

    fun categoryNeed(): VipNeed {
        val lvl = App.instance.vip.level
        val next = if (lvl < 1) 1 else 2
        return VipNeed(
            next,
            "Limite de categorias",
            "Você já tem ${VipLimits.maxCategories(lvl)} categorias, o máximo do seu plano.",
        )
    }
}
