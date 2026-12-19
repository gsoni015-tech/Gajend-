#!/bin/bash
STORE_PASS="${STORE_PASSWORD:-android}"
KEY_PASS="${KEY_PASSWORD:-$STORE_PASS}"
ALIAS_NAME="${KEY_ALIAS:-upload}"
keytool -genkeypair -v -keystore my-upload-key.jks -alias "$ALIAS_NAME" -keyalg RSA -keysize 2048 -validity 10000 -storepass "$STORE_PASS" -keypass "$KEY_PASS" -dname "CN=Narayani, O=Narayani, L=City, ST=State, C=IN"
base64 -w 0 my-upload-key.jks 2>/dev/null || base64 my-upload-key.jks | tr -d '\n'
