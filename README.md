# CifraClave — App Nativa Android (Gratis con GitHub)

**Package ID:** `com.cifraclave.android` · **Versión:** `1.0.0`  
Autorrelleno nativo de contraseñas + Proveedor de Passkeys ES256 (Android 14+).

---

## Opción 1 (Recomendada): Compilar y descargar el APK gratis con GitHub (sin Android Studio)

No necesitas pagar Google Play ($25 USD) ni instalar Android Studio en tu PC. GitHub ofrece **2,000 minutos gratis al mes** en repositorios privados (esta compilación tarda ~3 minutos).

1. Entra a [github.com/new](https://github.com/new) y crea un repositorio **Privado** (por ejemplo `cifraclave-android`).
2. Descomprime este `.zip`, entra a la carpeta `cifraclave-android` y sube **todo su contenido** al repositorio:
   - **Tip importante:** si subes arrastrando archivos en la web de GitHub, activa **"Mostrar archivos ocultos"** (`Ctrl+H` en Linux, `Cmd+Shift+.` en Mac, o "Elementos ocultos" en Windows) para que se incluya la carpeta `.github`.
   - También puedes subirlo con Git:
     ```bash
     git init
     git add .
     git commit -m "CifraClave Android inicial"
     git branch -M main
     git remote add origin https://github.com/TU_USUARIO/cifraclave-android.git
     git push -u origin main
     ```
3. En tu repositorio de GitHub, abre la pestaña **Actions** y verás ejecutándose **`Compilar APK de CifraClave (Gratis)`** (también puedes lanzarlo cuando quieras con **Run workflow**).
4. Al terminar (~3 minutos), abre GitHub desde el navegador de tu teléfono Android, entra a **Releases** (o a **Artifacts** dentro del workflow) y toca **`CifraClave-v1.0.0.apk`** para descargarlo e instalarlo gratis.
5. Abre **CifraClave** en tu Android → pestaña **Sistema** → activa:
   - **Autorrelleno de contraseñas**
   - **Proveedor de Passkeys (Android 14+)**
   - Importa tu archivo cifrado `.cifraclave-sync.json` o crea tu bóveda local cifrada.

---

## Opción 2: Compilar localmente con Android Studio ($0)

1. Abre Android Studio (Ladybug 2024.2 o superior) → **Open** → selecciona la carpeta `cifraclave-android`.
2. Conecta tu Android por USB (Depuración USB activa) y pulsa **Run (▶)** o genera el APK en **Build → Build Bundle(s) / APK(s) → Build APK(s)**.

## Opcional: Sincronización directa con Firebase en GitHub

Nunca subas `app/google-services.json` al repositorio (está bloqueado en `.gitignore`). Si deseas activarlo en GitHub Actions de forma privada:
1. Codifica tu `google-services.json` en Base64.
2. En tu repositorio de GitHub ve a **Settings → Secrets and variables → Actions → New repository secret**.
3. Crea el secreto `GOOGLE_SERVICES_JSON_B64` con el contenido Base64 y vuelve a ejecutar el workflow.
