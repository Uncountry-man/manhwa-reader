#!/usr/bin/env python3
"""Gera um código de ativação do Komi VIP.

Uso:
    python3 tools/vip.py PLANO PERIODO ID_DO_APARELHO

    PLANO    plus | pro | ultra
    PERIODO  mensal | anual | vitalicio | <número de dias>
    ID       o "ID do aparelho" que o usuário mandou (ex.: A1B2-C3D4)

Exemplo:
    python3 tools/vip.py pro anual A1B2-C3D4

Antes de gerar, confira no app do banco se o Pix chegou com o valor do plano
(o identificador do pedido aparece como KOMI + código do pedido).

Precisa de vip-key.pem na raiz do projeto (fica fora do git; backup em ~/komi-chave-backup).
"""
import base64
import datetime as dt
import os
import secrets
import sys

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.asymmetric.utils import decode_dss_signature

TIERS = {"plus": 1, "pro": 2, "ultra": 3}
PERIODS = {"mensal": 31, "anual": 366}
EPOCH = dt.date(2026, 1, 1)
KEY = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "vip-key.pem")


def main() -> None:
    if len(sys.argv) != 4:
        sys.exit(__doc__)
    plan, period, device = sys.argv[1].lower(), sys.argv[2].lower(), sys.argv[3]
    if plan not in TIERS:
        sys.exit(f"plano inválido: {plan} (use plus, pro ou ultra)")
    device_hex = device.upper().replace("-", "").strip()
    if len(device_hex) != 8 or any(c not in "0123456789ABCDEF" for c in device_hex):
        sys.exit(f"ID do aparelho inválido: {device} (formato A1B2-C3D4)")

    if period in ("vitalicio", "vitalício"):
        days, until = 0xFFFF, "vitalício"
    else:
        n = PERIODS.get(period) or (int(period) if period.isdigit() else None)
        if not n:
            sys.exit(f"período inválido: {period} (use mensal, anual, vitalicio ou nº de dias)")
        end = dt.date.today() + dt.timedelta(days=n)
        days, until = (end - EPOCH).days, end.strftime("%d/%m/%Y")

    payload = bytes([1, TIERS[plan]]) + days.to_bytes(2, "big") + bytes.fromhex(device_hex) + secrets.token_bytes(2)
    with open(KEY, "rb") as f:
        key = serialization.load_pem_private_key(f.read(), None)
    r, s = decode_dss_signature(key.sign(payload, ec.ECDSA(hashes.SHA256())))
    raw = payload + r.to_bytes(32, "big") + s.to_bytes(32, "big")
    code = "KOMI-" + base64.b32encode(raw).decode().rstrip("=")

    print(f"Plano: {plan.capitalize()} · válido até {until} · aparelho {device.upper()}\n")
    print(code)


if __name__ == "__main__":
    main()
