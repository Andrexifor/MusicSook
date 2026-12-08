# Cómo generar una versión (APK de release)

## Requisitos (solo la primera vez)

La firma de release vive **fuera del repositorio**:

- Keystore: `C:\Users\andre\keystores\musicsook-release.jks` (alias `musicsook`).
- Contraseñas: en `local.properties` (`release.storeFile`, `release.storePassword`, `release.keyAlias`, `release.keyPassword`).

> ⚠️ **Respalda el `.jks` y la contraseña** (por ejemplo en un gestor de contraseñas y un USB).
> Si se pierden, las próximas versiones no podrán instalarse encima de la anterior: habría que desinstalar
> (y se pierden playlists y descargas).

SHA-1 del certificado de release: `11:47:3E:5A:E1:B9:35:97:32:08:F6:0C:19:61:AC:52:8C:96:EE:CE`
(agregarlo también a la restricción Android de la API key de YouTube).

## Pasos

1. Subir la versión en `app/build.gradle.kts`: `appVersionName` (p. ej. `1.1.0`) y `versionCode` (+1).
2. Actualizar `CHANGELOG.md`.
3. `./gradlew :app:testDebugUnitTest :app:assembleRelease`
4. El APK queda en `app/build/outputs/apk/release/MusicSook-v<versión>-release.apk`.
5. Probarlo en el emulador o un teléfono limpio.
6. `git tag v<versión>` y `git push origin v<versión>`; adjuntar el APK en un Release de GitHub.

## Instalar el APK en un teléfono

- Copiar el `.apk` al teléfono y abrirlo, o `adb install MusicSook-v1.0.0-release.apk`.
- Android pedirá permitir "Instalar apps desconocidas" para la app desde la que se abre (Archivos, Chrome…).
- Si ya está instalada la versión de desarrollo (firmada con la clave de debug de Android Studio),
  hay que **desinstalarla primero**: Android no deja reemplazar una app firmada con otra clave.
