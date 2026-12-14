# Reproducible Builds für AMARadio 1.67+ (Komplettes Ubuntu- & `fdroidserver`-Setup)

Diese Anleitung beschreibt den kompletten Aufbau auf einem frischen Ubuntu-System (ab Ubuntu 24.04 LTS) inklusive `fdroidserver`, **OpenJDK 25** und Android SDK, um den Reproducible Build für **AMARadio 1.67 (`versionCode: 198`)** (und nachfolgende Releases) direkt aus dem Quellcode gegen die veröffentlichte GitHub-Release-APK (`AMARadio_1.67_foss.apk`) zu prüfen.

## 1. Systempakete, OpenJDK 25 und `fdroidserver` installieren

Installiere die benötigten Pakete und binde das offizielle F-Droid-PPA ein. **OpenJDK 25** ist zwingend erforderlich, damit der erzeugte Bytecode (`classes.dex`) und das ART-Profil (`baseline.prof`) exakt mit der Referenz-APK übereinstimmen.

```bash
cd ~
sudo apt-get update && sudo apt-get install -y software-properties-common curl git git-lfs python3 unzip
sudo add-apt-repository -y universe
sudo add-apt-repository -y ppa:fdroid/fdroidserver
sudo apt-get update && sudo apt-get install -y openjdk-25-jdk fdroidserver
sudo update-java-alternatives -s java-1.25.0-openjdk-amd64 || sudo update-java-alternatives -a

fdroid --version && java -version
```

## 2. Android SDK unter `/opt/android-sdk` installieren

Lade die Android Command-Line-Tools herunter, akzeptiere die Lizenzen und installiere die für AMARadio 1.67 (`compileSdk 37`, `compileSdkMinor 2`) benötigten `platforms` und `build-tools`:

```bash
sudo mkdir -p /opt/android-sdk/cmdline-tools && sudo chown -R "$USER:$USER" /opt/android-sdk
cd /opt/android-sdk/cmdline-tools

curl -sSfL "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip" -o cmdline-tools.zip
unzip -q cmdline-tools.zip && mv cmdline-tools latest && rm -f cmdline-tools.zip

yes | /opt/android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=/opt/android-sdk --licenses >/dev/null
/opt/android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=/opt/android-sdk \
  "platform-tools" \
  "platforms;android-36" \
  "platforms;android-37.0" \
  "platforms;android-37.2" \
  "build-tools;36.0.0" \
  "build-tools;37.0.0"

ls -la /opt/android-sdk/platforms /opt/android-sdk/build-tools
```

## 3. `fdroiddata` klonen, Metadaten für 1.67 (198) setzen und Build starten

Dieser Block lädt die Upstream-YAML-Datei von GitLab, fügt den fertigen Build-Eintrag für **Version `1.67` (`versionCode: 198`)** mit korrekter YAML-Einrückung ein und führt den Vergleich gegen `AMARadio_1.67_foss.apk` aus. Ersetze `<COMMIT_SHA>` durch den tatsächlichen Release-Commit-Hash (oder Tag):

```bash
export VERSION_NAME="1.67"
export VERSION_CODE="198"
export COMMIT_SHA="<COMMIT_SHA>"

mkdir -p ~/fdroid && cd ~/fdroid
git clone https://gitlab.com/fdroid/fdroiddata.git 2>/dev/null || true
cd ~/fdroid/fdroiddata

# Upstream-Metadaten von GitLab abrufen
curl -sSfL "https://gitlab.com/fdroid/fdroiddata/-/raw/master/metadata/com.ounben.amaradio.yml" -o metadata/com.ounben.amaradio.yml

# Build-Block für AMARadio einfügen
python3 -c '
import os
p = "metadata/com.ounben.amaradio.yml"
txt = open(p, encoding="utf-8").read()
anchor = "\nAllowedAPKSigningKeys:"
block = f"""
  - versionName: '\''{os.environ["VERSION_NAME"]}'\''
    versionCode: {os.environ["VERSION_CODE"]}
    commit: {os.environ["COMMIT_SHA"]}
    subdir: app
    sudo:
      - apt-get update
      - apt-get install -y git-lfs openjdk-25-jdk-headless
      - update-java-alternatives -a
    gradle:
      - foss
    prebuild:
      - cd ..
      - git lfs install
      - git lfs fetch
      - git lfs pull
    scandelete:
      - docs
"""
assert anchor in txt
open(p, "w", encoding="utf-8").write(txt.replace(anchor, block + anchor, 1))
'

# Metadaten prüfen und eventuelle alte Artefakte entfernen
fdroid lint com.ounben.amaradio
rm -rf build/com.ounben.amaradio "repo/com.ounben.amaradio_${VERSION_CODE}.apk" "unsigned/com.ounben.amaradio_${VERSION_CODE}"*

# Umgebungsvariablen setzen und Reproducible Build starten
export GIT_LFS_SKIP_SMUDGE=1
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH="$JAVA_HOME/bin:$PATH"

java -version
fdroid build -v -l "com.ounben.amaradio:${VERSION_CODE}"
```

## 4. Erwartete Ausgabe bei erfolgreichem Test

```text
INFO: Successfully built version 1.67 of com.ounben.amaradio from <COMMIT_SHA>
INFO: ...retrieving https://github.com/ounben/AMARadio/releases/download/1.67/AMARadio_1.67_foss.apk
INFO: ...successfully verified
INFO: compared built binary to supplied reference binary successfully
INFO: supplied reference binary has allowed signer 11f88adfee8f90872d6b580a05a9eecea9e6fe6419374c00be4ada476fdc7162
INFO: success: com.ounben.amaradio
INFO: 1 build succeeded
```
