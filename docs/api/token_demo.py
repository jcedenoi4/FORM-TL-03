"""Emite un JWT local para el docente del expediente de demostración de deploy/db."""
import base64
import hashlib
import hmac
import json
import os
import time
from pathlib import Path


def codificar(datos):
    return base64.urlsafe_b64encode(datos).rstrip(b"=")


def clave_local():
    secreto = os.getenv("JWT_SECRET")
    archivo = Path(__file__).resolve().parents[2] / ".env"
    if not secreto and archivo.exists():
        for linea in archivo.read_text(encoding="utf-8-sig").splitlines():
            nombre, _, valor = linea.partition("=")
            if nombre.strip() == "JWT_SECRET":
                secreto = valor.strip().strip("\"'")
    if not secreto or len(secreto.encode()) < 32:
        raise SystemExit("Define JWT_SECRET en .env con al menos 32 bytes.")
    return secreto.encode()


def emitir():
    ahora = int(time.time())
    datos = {
        "sub": "b225776d-02a5-425e-abbf-8309281ba809",
        "iat": ahora,
        "exp": ahora + 3600,
    }
    cabecera = codificar(b'{"alg":"HS256","typ":"JWT"}')
    cuerpo = codificar(json.dumps(datos).encode())
    contenido = cabecera + b"." + cuerpo
    firma = hmac.new(clave_local(), contenido, hashlib.sha256).digest()
    return (contenido + b"." + codificar(firma)).decode()


if __name__ == "__main__":
    print(emitir())
