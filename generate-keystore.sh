#!/bin/bash
keytool -genkeypair -v -keystore release.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000 -storepass mypassword -keypass mypassword -dname "CN=Narayani, O=Narayani, L=City, ST=State, C=IN"
base64 release.jks
