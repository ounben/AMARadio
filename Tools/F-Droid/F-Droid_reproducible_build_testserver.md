# Reproducible Builds für AMARadio 1.62 (Komplettes Ubuntu- & `fdroidserver`-Setup)



Diese Anleitung beschreibt den kompletten Aufbau auf einem frischen Ubuntu-System inklusive `fdroidserver`, OpenJDK 21 und Android SDK, um den Reproducible Build für **AMARadio 1.62 (`versionCode: 193`)** direkt aus dem Quellcode gegen die veröffentlichte GitHub-Release-APK (`AMARadio_1.62_foss.apk`) zu prüfen.



## 1. Systempakete, OpenJDK 21 und `fdroidserver` installieren



Installiere die benötigten Pakete und binde das offizielle F-Droid-PPA ein. **OpenJDK 21** ist zwingend erforderlich, damit der erzeugte Bytecode (`classes.dex`) und das ART-Profil (`baseline.prof`) exakt mit der Referenz-APK übereinstimmen.



```bash

cd ~

sudo apt-get update && sudo apt-get install -y software-properties-common curl git git-lfs python3 unzip openjdk-21-jdk

sudo add-apt-repository -y ppa:fdroid/fdroidserver

sudo apt-get update && sudo apt-get install -y fdroidserver



fdroid --version && java -version

```



## 2. Android SDK unter `/opt/android-sdk` installieren



Lade die Android Command-Line-Tools herunter, akzeptiere die Lizenzen und installiere die für AMARadio 1.62 benötigten `platforms` und `build-tools`:



```bash

sudo mkdir -p /opt/android-sdk/cmdline-tools && sudo chown -R "$USER:$USER" /opt/android-sdk

cd /opt/android-sdk/cmdline-tools



curl -sSfL "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip" -o cmdline-tools.zip

unzip -q cmdline-tools.zip && mv cmdline-tools latest && rm -f cmdline-tools.zip



yes | /opt/android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=/opt/android-sdk --licenses >/dev/null

/opt/android-sdk/cmdline-tools/latest/bin/sdkmanager --sdk_root=/opt/android-sdk \

  "platform-tools" \

  "platforms;android-36" \

  "platforms;android-37" \

  "build-tools;35.0.0" \

  "build-tools;36.0.0"



ls -la /opt/android-sdk/platforms /opt/android-sdk/build-tools

```



## 3. `fdroiddata` klonen, Metadaten für 1.62 (193) setzen und Build starten



Dieser Block lädt die Upstream-YAML-Datei von GitLab, fügt den fertigen Build-Eintrag für **Version `1.62` (`versionCode: 193`, Commit `a3c96c0465c4c5cd9ab2935392baaec8df68f63d`)** mit korrekter YAML-Einrückung ein und führt den Vergleich gegen `AMARadio_1.62_foss.apk` aus:



```bash

mkdir -p ~/fdroid && cd ~/fdroid

git clone https://gitlab.com/fdroid/fdroiddata.git 2>/dev/null || true

cd ~/fdroid/fdroiddata



# Upstream-Metadaten von GitLab abrufen

curl -sSfL "https://gitlab.com/fdroid/fdroiddata/-/raw/master/metadata/com.ounben.amaradio.yml" -o metadata/com.ounben.amaradio.yml



# Build-Block für AMARadio 1.62 (193) einfügen

python3 -c '

p = "metadata/com.ounben.amaradio.yml"

txt = open(p, encoding="utf-8").read()

anchor = "\nAllowedAPKSigningKeys:"

block = """

  - versionName: '\''1.62'\''

    versionCode: 193

    commit: a3c96c0465c4c5cd9ab2935392baaec8df68f63d

    subdir: app

    sudo:

      - apt-get update

      - apt-get install -y git-lfs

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



# Metadaten prüfen und eventuelle alte Artefakte von 193 entfernen

fdroid lint com.ounben.amaradio

rm -rf build/com.ounben.amaradio repo/com.ounben.amaradio_193.apk unsigned/com.ounben.amaradio_193*



# Umgebungsvariablen setzen und Reproducible Build für 1.62 (193) starten

export GIT_LFS_SKIP_SMUDGE=1

export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64

export ANDROID_HOME=/opt/android-sdk

export ANDROID_SDK_ROOT=/opt/android-sdk

export PATH="$JAVA_HOME/bin:$PATH"



fdroid build -v -l com.ounben.amaradio:193

```



## 4. Erwartete Ausgabe bei erfolgreichem Test



```text

INFO: Successfully built version 1.62 of com.ounben.amaradio from a3c96c0465c4c5cd9ab2935392baaec8df68f63d

INFO: ...retrieving https://github.com/ounben/AMARadio/releases/download/1.62/AMARadio_1.62_foss.apk

INFO: ...successfully verified

INFO: compared built binary to supplied reference binary successfully

INFO: supplied reference binary has allowed signer 11f88adfee8f90872d6b580a05a9eecea9e6fe6419374c00be4ada476fdc7162

INFO: success: com.ounben.amaradio

INFO: 1 build succeeded

```