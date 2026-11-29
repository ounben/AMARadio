import os
import re

translations_data = """
[values-af]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Android Auto-stasieaansig</string>

[values-am]
<string name="fcast_volume">ድምጽ</string>
<string name="settings_android_auto_layout">የAndroid Auto ጣቢያ እይታ</string>

[values-ar]
<string name="fcast_volume">مستوى الصوت</string>
<string name="settings_android_auto_layout">عرض محطة Android Auto</string>

[values-as]
<string name="fcast_volume">ভলিউম</string>
<string name="settings_android_auto_layout">Android Auto ষ্টেচন দৃশ্য</string>

[values-az]
<string name="fcast_volume">Səs səviyyəsi</string>
<string name="settings_android_auto_layout">Android Auto stansiya görünüşü</string>

[values-be]
<string name="fcast_volume">Гучнасць</string>
<string name="settings_android_auto_layout">Выгляд станцыі Android Auto</string>

[values-bg]
<string name="fcast_volume">Сила на звука</string>
<string name="settings_android_auto_layout">Изглед за станция в Android Auto</string>

[values-bn]
<string name="fcast_volume">ভলিউম</string>
<string name="settings_android_auto_layout">Android Auto স্টেশন ভিউ</string>

[values-bs]
<string name="fcast_volume">Jačina zvuka</string>
<string name="settings_android_auto_layout">Prikaz stanice za Android Auto</string>

[values-ca]
<string name="fcast_volume">Volum</string>
<string name="settings_android_auto_layout">Vista d\'emissora d\'Android Auto</string>

[values-cs]
<string name="fcast_volume">Hlasitost</string>
<string name="settings_android_auto_layout">Zobrazení stanice pro Android Auto</string>

[values-da]
<string name="fcast_volume">Lydstyrke</string>
<string name="settings_android_auto_layout">Android Auto-stationsvisning</string>

[values-de]
<string name="fcast_volume">Lautstärke</string>
<string name="settings_android_auto_layout">Android Auto-Senderansicht</string>

[values-el]
<string name="fcast_volume">Ένταση</string>
<string name="settings_android_auto_layout">Προβολή σταθμού Android Auto</string>

[values-es]
<string name="fcast_volume">Volumen</string>
<string name="settings_android_auto_layout">Vista de emisora de Android Auto</string>

[values-et]
<string name="fcast_volume">Helitugevus</string>
<string name="settings_android_auto_layout">Android Auto jaamavaade</string>

[values-eu]
<string name="fcast_volume">Bolumena</string>
<string name="settings_android_auto_layout">Android Auto irrati-ikuspegia</string>

[values-fa]
<string name="fcast_volume">میزان صدا</string>
<string name="settings_android_auto_layout">نمای ایستگاه Android Auto</string>

[values-fi]
<string name="fcast_volume">Äänenvoimakkuus</string>
<string name="settings_android_auto_layout">Android Auto -asemanäkymä</string>

[values-fil]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">View ng istasyon ng Android Auto</string>

[values-fr]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Vue de la station Android Auto</string>

[values-ga]
<string name="fcast_volume">Airde fuaime</string>
<string name="settings_android_auto_layout">Amharc stáisiúin Android Auto</string>

[values-gl]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Vista de emisora de Android Auto</string>

[values-gu]
<string name="fcast_volume">વોલ્યુમ</string>
<string name="settings_android_auto_layout">Android Auto સ્ટેશન વ્યૂ</string>

[values-ha]
<string name="fcast_volume">Ƙarar sauti</string>
<string name="settings_android_auto_layout">Duban tasha na Android Auto</string>

[values-he]
<string name="fcast_volume">עוצמת קול</string>
<string name="settings_android_auto_layout">תצוגת תחנה ב-Android Auto</string>

[values-hi]
<string name="fcast_volume">वॉल्यूम</string>
<string name="settings_android_auto_layout">Android Auto स्टेशन दृश्य</string>

[values-hr]
<string name="fcast_volume">Glasnoća</string>
<string name="settings_android_auto_layout">Prikaz stanice za Android Auto</string>

[values-hu]
<string name="fcast_volume">Hangerő</string>
<string name="settings_android_auto_layout">Android Auto állomásnézet</string>

[values-hy]
<string name="fcast_volume">Ձայնի բարձրությունը</string>
<string name="settings_android_auto_layout">Android Auto կայանի տեսք</string>

[values-id]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Tampilan stasiun Android Auto</string>

[values-ig]
<string name="fcast_volume">Olu</string>
<string name="settings_android_auto_layout">Nlele ọdụ Android Auto</string>

[values-in]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Tampilan stasiun Android Auto</string>

[values-is]
<string name="fcast_volume">Hljóðstyrkur</string>
<string name="settings_android_auto_layout">Android Auto stöðvasýn</string>

[values-it]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Visualizzazione stazione Android Auto</string>

[values-iw]
<string name="fcast_volume">עוצמת קול</string>
<string name="settings_android_auto_layout">תצוגת תחנה ב-Android Auto</string>

[values-ja]
<string name="fcast_volume">音量</string>
<string name="settings_android_auto_layout">Android Auto 放送局ビュー</string>

[values-ji]
<string name="fcast_volume">הילכיקייט</string>
<string name="settings_android_auto_layout">Android Auto סטאַנציע מיינונג</string>

[values-ka]
<string name="fcast_volume">ხმა</string>
<string name="settings_android_auto_layout">Android Auto სადგურის ხედი</string>

[values-kk]
<string name="fcast_volume">Дыбыс</string>
<string name="settings_android_auto_layout">Android Auto станциясының көрінісі</string>

[values-km]
<string name="fcast_volume">កម្រិតសំឡេង</string>
<string name="settings_android_auto_layout">ទិដ្ឋភាពស្ថានីយ Android Auto</string>

[values-kn]
<string name="fcast_volume">ಧ್ವನಿ ಮಟ್ಟ</string>
<string name="settings_android_auto_layout">Android Auto ನಿಲ್ದಾಣದ ನೋಟ</string>

[values-ko]
<string name="fcast_volume">볼륨</string>
<string name="settings_android_auto_layout">Android Auto 방송국 보기</string>

[values-ky]
<string name="fcast_volume">Үн деңгээли</string>
<string name="settings_android_auto_layout">Android Auto станциясынын көрүнүшү</string>

[values-lo]
<string name="fcast_volume">ລະດັບສຽງ</string>
<string name="settings_android_auto_layout">ມຸມມອງສະຖານີ Android Auto</string>

[values-lt]
<string name="fcast_volume">Garsumas</string>
<string name="settings_android_auto_layout">Android Auto stoties rodinys</string>

[values-lv]
<string name="fcast_volume">Skaļums</string>
<string name="settings_android_auto_layout">Android Auto stacijas skats</string>

[values-mk]
<string name="fcast_volume">Јачина на звук</string>
<string name="settings_android_auto_layout">Приказ на станица за Android Auto</string>

[values-ml]
<string name="fcast_volume">ശബ്ദം</string>
<string name="settings_android_auto_layout">Android Auto സ്റ്റേഷൻ കാഴ്ച</string>

[values-mn]
<string name="fcast_volume">Дууны түвшин</string>
<string name="settings_android_auto_layout">Android Auto станцын харагдац</string>

[values-mr]
<string name="fcast_volume">आवाज</string>
<string name="settings_android_auto_layout">Android Auto स्टेशन दृश्य</string>

[values-ms]
<string name="fcast_volume">Kelantangan</string>
<string name="settings_android_auto_layout">Paparan stesen Android Auto</string>

[values-mt]
<string name="fcast_volume">Volum</string>
<string name="settings_android_auto_layout">Dehra tal-istazzjon fuq Android Auto</string>

[values-my]
<string name="fcast_volume">အသံအတိုးအကျယ်</string>
<string name="settings_android_auto_layout">Android Auto ဌာနမြင်ကွင်း</string>

[values-nb]
<string name="fcast_volume">Volum</string>
<string name="settings_android_auto_layout">Android Auto-stasjonsvisning</string>

[values-ne]
<string name="fcast_volume">भोल्युम</string>
<string name="settings_android_auto_layout">Android Auto स्टेसन दृश्य</string>

[values-nl]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Android Auto-zenderweergave</string>

[values-nn]
<string name="fcast_volume">Volum</string>
<string name="settings_android_auto_layout">Android Auto-stasjonsvising</string>

[values-or]
<string name="fcast_volume">ଭଲ୍ୟୁମ୍</string>
<string name="settings_android_auto_layout">Android Auto ଷ୍ଟେସନ୍ ଦୃଶ୍ୟ</string>

[values-pa]
<string name="fcast_volume">ਵਾਲੀਅਮ</string>
<string name="settings_android_auto_layout">Android Auto ਸਟੇਸ਼ਨ ਦ੍ਰਿਸ਼</string>

[values-pl]
<string name="fcast_volume">Głośność</string>
<string name="settings_android_auto_layout">Widok stacji w Android Auto</string>

[values-ps]
<string name="fcast_volume">غږ</string>
<string name="settings_android_auto_layout">د Android Auto سټېشن لید</string>

[values-pt]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Vista da estação no Android Auto</string>

[values-pt-rBR]
<string name="fcast_volume">Volume</string>
<string name="settings_android_auto_layout">Visualização da estação no Android Auto</string>

[values-rm]
<string name="fcast_volume">Volum</string>
<string name="settings_android_auto_layout">Vista da l\'emettur per Android Auto</string>

[values-ro]
<string name="fcast_volume">Volum</string>
<string name="settings_android_auto_layout">Vizualizare post Android Auto</string>

[values-ru]
<string name="fcast_volume">Громкость</string>
<string name="settings_android_auto_layout">Вид станции в Android Auto</string>

[values-si]
<string name="fcast_volume">ශබ්ද මට්ටම</string>
<string name="settings_android_auto_layout">Android Auto නාලිකා දර්ශනය</string>

[values-sk]
<string name="fcast_volume">Hlasitosť</string>
<string name="settings_android_auto_layout">Zobrazenie stanice pre Android Auto</string>

[values-sl]
<string name="fcast_volume">Glasnost</string>
<string name="settings_android_auto_layout">Pogled postaje za Android Auto</string>

[values-sq]
<string name="fcast_volume">Volumi</string>
<string name="settings_android_auto_layout">Pamja e stacionit në Android Auto</string>

[values-sr]
<string name="fcast_volume">Јачина звука</string>
<string name="settings_android_auto_layout">Приказ станице за Android Auto</string>

[values-sv]
<string name="fcast_volume">Volym</string>
<string name="settings_android_auto_layout">Android Auto-stationsvy</string>

[values-sw]
<string name="fcast_volume">Sauti</string>
<string name="settings_android_auto_layout">Mwonekano wa kituo cha Android Auto</string>

[values-ta]
<string name="fcast_volume">ஒலி அளவு</string>
<string name="settings_android_auto_layout">Android Auto நிலையக் காட்சி</string>

[values-te]
<string name="fcast_volume">వాల్యూమ్</string>
<string name="settings_android_auto_layout">Android Auto స్టేషన్ వీక్షణ</string>

[values-th]
<string name="fcast_volume">ระดับเสียง</string>
<string name="settings_android_auto_layout">มุมมองสถานี Android Auto</string>

[values-tr]
<string name="fcast_volume">Ses seviyesi</string>
<string name="settings_android_auto_layout">Android Auto istasyon görünümü</string>

[values-uk]
<string name="fcast_volume">Гучність</string>
<string name="settings_android_auto_layout">Вигляд станції в Android Auto</string>

[values-ur]
<string name="fcast_volume">والیوم</string>
<string name="settings_android_auto_layout">Android Auto اسٹیشن منظر</string>

[values-uz]
<string name="fcast_volume">Ovoz balandligi</string>
<string name="settings_android_auto_layout">Android Auto stansiya ko‘rinishi</string>

[values-vi]
<string name="fcast_volume">Âm lượng</string>
<string name="settings_android_auto_layout">Chế độ xem đài Android Auto</string>

[values-xh]
<string name="fcast_volume">Ivolumu</string>
<string name="settings_android_auto_layout">Imboniselo yesitishi ye-Android Auto</string>

[values-yi]
<string name="fcast_volume">הילכיקייט</string>
<string name="settings_android_auto_layout">Android Auto סטאַנציע מיינונג</string>

[values-yo]
<string name="fcast_volume">Ìwọ̀n ohùn</string>
<string name="settings_android_auto_layout">Ìwò ibùdó Android Auto</string>

[values-zh-rCN]
<string name="fcast_volume">音量</string>
<string name="settings_android_auto_layout">Android Auto 电台视图</string>

[values-zh-rHK]
<string name="fcast_volume">音量</string>
<string name="settings_android_auto_layout">Android Auto 電台視圖</string>

[values-zh-rTW]
<string name="fcast_volume">音量</string>
<string name="settings_android_auto_layout">Android Auto 電台視圖</string>

[values-zu]
<string name="fcast_volume">Ivolumu</string>
<string name="settings_android_auto_layout">Ukubukwa kwesiteshi kwe-Android Auto</string>
"""

root_dir = "C:/Users/bou/StudioProjects/AMARadio/app/src/main/res"

blocks = re.split(r'\[(values-[a-zA-Z0-9-]+)\]', translations_data)
updated_count = 0

for i in range(1, len(blocks), 2):
    folder_name = blocks[i]
    content = blocks[i+1].strip()

    xml_path = os.path.join(root_dir, folder_name, "strings.xml")
    if not os.path.exists(xml_path):
        print(f"Übersprungen (nicht gefunden): {xml_path}")
        continue

    with open(xml_path, "r", encoding="utf-8") as f:
        existing_xml = f.read()

    lines_to_add = []
    for line in content.splitlines():
        line = line.strip()
        if not line:
            continue
        match = re.search(r'name="([^"]+)"', line)
        if match:
            key = match.group(1)
            pattern = re.compile(rf'^\s*<string name="{key}".*?</string>\s*\n?', re.MULTILINE | re.DOTALL)
            existing_xml = pattern.sub('', existing_xml)

            val_match = re.search(r'>([^<]+)<', line)
            if val_match:
                val = val_match.group(1)
                val_escaped = re.sub(r"(?<!\\)'", r"\'", val)
                line = line.replace(f">{val}<", f">{val_escaped}<")

            lines_to_add.append("    " + line)

    if "</resources>" in existing_xml:
        new_content = existing_xml.replace("</resources>", "\n".join(lines_to_add) + "\n</resources>")
    else:
        new_content = existing_xml + "\n" + "\n".join(lines_to_add)

    with open(xml_path, "w", encoding="utf-8") as f:
        f.write(new_content)
    updated_count += 1

print(f"Fertig: {updated_count} Dateien aktualisiert.")