import os
import re

translations_data = """
[values-af]
<string name="accessibility_date_disabled_repeat">Datum is gedeaktiveer omdat herhaling aktief is</string>
<string name="action_add_alarm">Voeg alarm by</string>
<string name="action_alarm">Alarm</string>

[values-am]
<string name="accessibility_date_disabled_repeat">መድገም ገቢር ስለሆነ ቀኑ ተሰናክሏል</string>
<string name="action_add_alarm">ማንቂያ ያክሉ</string>
<string name="action_alarm">ማንቂያ</string>

[values-ar]
<string name="accessibility_date_disabled_repeat">تم تعطيل التاريخ لأن التكرار نشط</string>
<string name="action_add_alarm">إضافة منبه</string>
<string name="action_alarm">منبه</string>

[values-as]
<string name="accessibility_date_disabled_repeat">পুনৰাবৃত্তি সক্ৰিয় থকাৰ বাবে তাৰিখ নিষ্ক্ৰিয় কৰা হৈছে</string>
<string name="action_add_alarm">এলাৰ্ম যোগ কৰক</string>
<string name="action_alarm">এলাৰ্ম</string>

[values-az]
<string name="accessibility_date_disabled_repeat">Təkrarlama aktiv olduğu üçün tarix deaktiv edilib</string>
<string name="action_add_alarm">Siqnal əlavə et</string>
<string name="action_alarm">Siqnal</string>

[values-be]
<string name="accessibility_date_disabled_repeat">Дата адключана, бо актыўны паўтор</string>
<string name="action_add_alarm">Дадаць будзільнік</string>
<string name="action_alarm">Будзільнік</string>

[values-bg]
<string name="accessibility_date_disabled_repeat">Датата е деактивирана, защото повторението е активно</string>
<string name="action_add_alarm">Добавяне на аларма</string>
<string name="action_alarm">Аларма</string>

[values-bn]
<string name="accessibility_date_disabled_repeat">পুনরাবৃত্তি সক্রিয় থাকায় তারিখ নিষ্ক্রিয় করা হয়েছে</string>
<string name="action_add_alarm">অ্যালার্ম যোগ করুন</string>
<string name="action_alarm">অ্যালার্ম</string>

[values-bs]
<string name="accessibility_date_disabled_repeat">Datum je onemogućen jer je ponavljanje aktivno</string>
<string name="action_add_alarm">Dodaj alarm</string>
<string name="action_alarm">Alarm</string>

[values-ca]
<string name="accessibility_date_disabled_repeat">La data està desactivada perquè la repetició està activa</string>
<string name="action_add_alarm">Afegeix una alarma</string>
<string name="action_alarm">Alarma</string>

[values-cs]
<string name="accessibility_date_disabled_repeat">Datum je zakázáno, protože je aktivní opakování</string>
<string name="action_add_alarm">Přidat budík</string>
<string name="action_alarm">Budík</string>

[values-da]
<string name="accessibility_date_disabled_repeat">Dato er deaktiveret, fordi gentagelse er aktiv</string>
<string name="action_add_alarm">Tilføj alarm</string>
<string name="action_alarm">Alarm</string>

[values-de]
<string name="accessibility_date_disabled_repeat">Datum ist deaktiviert, da Wiederholung aktiv ist</string>
<string name="action_add_alarm">Alarm hinzufügen</string>
<string name="action_alarm">Alarm</string>

[values-el]
<string name="accessibility_date_disabled_repeat">Η ημερομηνία είναι απενεργοποιημένη επειδή η επανάληψη είναι ενεργή</string>
<string name="action_add_alarm">Προσθήκη ειδοποίησης</string>
<string name="action_alarm">Ειδοποίηση</string>

[values-es]
<string name="accessibility_date_disabled_repeat">La fecha está desactivada porque la repetición está activa</string>
<string name="action_add_alarm">Añadir alarma</string>
<string name="action_alarm">Alarma</string>

[values-et]
<string name="accessibility_date_disabled_repeat">Kuupäev on keelatud, kuna kordus on aktiivne</string>
<string name="action_add_alarm">Lisa äratus</string>
<string name="action_alarm">Äratus</string>

[values-eu]
<string name="accessibility_date_disabled_repeat">Data desgaituta dago errepikapena aktibo dagoelako</string>
<string name="action_add_alarm">Gehitu alarma</string>
<string name="action_alarm">Alarma</string>

[values-fa]
<string name="accessibility_date_disabled_repeat">تاریخ غیرفعال است زیرا تکرار فعال است</string>
<string name="action_add_alarm">افزودن هشدار</string>
<string name="action_alarm">هشدار</string>

[values-fi]
<string name="accessibility_date_disabled_repeat">Päivämäärä on poistettu käytöstä, koska toisto on aktiivinen</string>
<string name="action_add_alarm">Lisää hälytys</string>
<string name="action_alarm">Hälytys</string>

[values-fil]
<string name="accessibility_date_disabled_repeat">Naka-disable ang petsa dahil aktibo ang pag-uulit</string>
<string name="action_add_alarm">Magdagdag ng alarma</string>
<string name="action_alarm">Alarma</string>

[values-fr]
<string name="accessibility_date_disabled_repeat">La date est désactivée car la répétition est active</string>
<string name="action_add_alarm">Ajouter une alarme</string>
<string name="action_alarm">Alarme</string>

[values-ga]
<string name="accessibility_date_disabled_repeat">Tá an dáta díchumasaithe mar gheall go bhfuil athrá gníomhach</string>
<string name="action_add_alarm">Cuir aláram leis</string>
<string name="action_alarm">Aláram</string>

[values-gl]
<string name="accessibility_date_disabled_repeat">A data está desactivada porque a repetición está activa</string>
<string name="action_add_alarm">Engadir alarma</string>
<string name="action_alarm">Alarma</string>

[values-gu]
<string name="accessibility_date_disabled_repeat">પુનરાવર્તન સક્રિય હોવાથી તારીખ અક્ષમ છે</string>
<string name="action_add_alarm">અલાર્મ ઉમેરો</string>
<string name="action_alarm">અલાર્મ</string>

[values-ha]
<string name="accessibility_date_disabled_repeat">An kashe kwanan wata saboda maimaitawa yana aiki</string>
<string name="action_add_alarm">Ƙara ƙararrawa</string>
<string name="action_alarm">Ƙararrawa</string>

[values-he]
<string name="accessibility_date_disabled_repeat">התאריך מושבת מכיוון שהחזרה פעילה</string>
<string name="action_add_alarm">הוסף התראה</string>
<string name="action_alarm">התראה</string>

[values-hi]
<string name="accessibility_date_disabled_repeat">दोहराव सक्रिय होने के कारण दिनांक अक्षम है</string>
<string name="action_add_alarm">अलार्म जोड़ें</string>
<string name="action_alarm">अलार्म</string>

[values-hr]
<string name="accessibility_date_disabled_repeat">Datum je onemogućen jer je ponavljanje aktivno</string>
<string name="action_add_alarm">Dodaj alarm</string>
<string name="action_alarm">Alarm</string>

[values-hu]
<string name="accessibility_date_disabled_repeat">A dátum le van tiltva, mert az ismétlés aktív</string>
<string name="action_add_alarm">Riasztás hozzáadása</string>
<string name="action_alarm">Riasztás</string>

[values-hy]
<string name="accessibility_date_disabled_repeat">Ամսաթիվն անջատված է, քանի որ կրկնությունն ակտիվ է</string>
<string name="action_add_alarm">Ավելացնել ահազանգ</string>
<string name="action_alarm">Ահազանգ</string>

[values-id]
<string name="accessibility_date_disabled_repeat">Tanggal dinonaktifkan karena pengulangan aktif</string>
<string name="action_add_alarm">Tambah alarm</string>
<string name="action_alarm">Alarm</string>

[values-ig]
<string name="accessibility_date_disabled_repeat">Agbanyụrụ ụbọchị n\'ihi na ikwugharị na-arụ ọrụ</string>
<string name="action_add_alarm">Tinye mkpu</string>
<string name="action_alarm">Mkpu</string>

[values-in]
<string name="accessibility_date_disabled_repeat">Tanggal dinonaktifkan karena pengulangan aktif</string>
<string name="action_add_alarm">Tambah alarm</string>
<string name="action_alarm">Alarm</string>

[values-is]
<string name="accessibility_date_disabled_repeat">Dagsetning er óvirk vegna þess að endurtaka er virk</string>
<string name="action_add_alarm">Bæta við vekjara</string>
<string name="action_alarm">Vekjari</string>

[values-it]
<string name="accessibility_date_disabled_repeat">La data è disabilitata perché la ripetizione è attiva</string>
<string name="action_add_alarm">Aggiungi allarme</string>
<string name="action_alarm">Allarme</string>

[values-iw]
<string name="accessibility_date_disabled_repeat">התאריך מושבת מכיוון שהחזרה פעילה</string>
<string name="action_add_alarm">הוסף התראה</string>
<string name="action_alarm">התראה</string>

[values-ja]
<string name="accessibility_date_disabled_repeat">リピートが有効なため、日付は無効です</string>
<string name="action_add_alarm">アラームを追加</string>
<string name="action_alarm">アラーム</string>

[values-ji]
<string name="accessibility_date_disabled_repeat">דאַטע איז פֿאַרקריפּלט ווײַל איבערחזרן איז אַקטיוו</string>
<string name="action_add_alarm">צוגעבן אַלאַרם</string>
<string name="action_alarm">אַלאַרם</string>

[values-ka]
<string name="accessibility_date_disabled_repeat">თარიღი გამორთულია, რადგან გამეორება აქტიურია</string>
<string name="action_add_alarm">მაღვიძარას დამატება</string>
<string name="action_alarm">მაღვიძარა</string>

[values-kk]
<string name="accessibility_date_disabled_repeat">Қайталау белсенді болғандықтан күн өшірілген</string>
<string name="action_add_alarm">Дабыл қосу</string>
<string name="action_alarm">Дабыл</string>

[values-km]
<string name="accessibility_date_disabled_repeat">កាលបរិច្ឆេទត្រូវបានបិទ ដោយសារការធ្វើម្តងទៀតសកម្ម</string>
<string name="action_add_alarm">បន្ថែមសំឡេងរោទិ៍</string>
<string name="action_alarm">សំឡេងរោទិ៍</string>

[values-kn]
<string name="accessibility_date_disabled_repeat">ಪುನರಾವರ್ತನೆ ಸಕ್ರಿಯವಾಗಿರುವುದರಿಂದ ದಿನಾಂಕ ನಿಷ್ಕ್ರಿಯಗೊಂಡಿದೆ</string>
<string name="action_add_alarm">ಅಲಾರಂ ಸೇರಿಸಿ</string>
<string name="action_alarm">ಅಲಾರಂ</string>

[values-ko]
<string name="accessibility_date_disabled_repeat">반복이 활성화되어 날짜가 비활성화되었습니다</string>
<string name="action_add_alarm">알람 추가</string>
<string name="action_alarm">알람</string>

[values-ky]
<string name="accessibility_date_disabled_repeat">Кайталоо активдүү болгондуктан күн өчүрүлдү</string>
<string name="action_add_alarm">Ойготкуч кошуу</string>
<string name="action_alarm">Ойготкуч</string>

[values-lo]
<string name="accessibility_date_disabled_repeat">ວັນທີຖືກປິດການນຳໃຊ້ເນື່ອງຈາກການເຮັດຊ້ຳເຮັດວຽກຢູ່</string>
<string name="action_add_alarm">ເພີ່ມໂມງປຸກ</string>
<string name="action_alarm">ໂມງປຸກ</string>

[values-lt]
<string name="accessibility_date_disabled_repeat">Data išjungta, nes aktyvus kartojimas</string>
<string name="action_add_alarm">Pridėti žadintuvą</string>
<string name="action_alarm">Žadintuvas</string>

[values-lv]
<string name="accessibility_date_disabled_repeat">Datums ir atspējots, jo atkārtošana ir aktīva</string>
<string name="action_add_alarm">Pievienot modinātāju</string>
<string name="action_alarm">Modinātājs</string>

[values-mk]
<string name="accessibility_date_disabled_repeat">Датумот е оневозможен бидејќи повторувањето е активно</string>
<string name="action_add_alarm">Додај аларм</string>
<string name="action_alarm">Аларм</string>

[values-ml]
<string name="accessibility_date_disabled_repeat">ആവർത്തനം സജീവമായതിനാൽ തീയതി പ്രവർത്തനരഹിതമാക്കി</string>
<string name="action_add_alarm">അലാറം ചേർക്കുക</string>
<string name="action_alarm">അലാറം</string>

[values-mn]
<string name="accessibility_date_disabled_repeat">Давталт идэвхтэй тул огноог идэвхгүй болгосон</string>
<string name="action_add_alarm">Сэрүүлэг нэмэх</string>
<string name="action_alarm">Сэрүүлэг</string>

[values-mr]
<string name="accessibility_date_disabled_repeat">पुनरावृत्ती सक्रिय असल्याने तारीख अक्षम केली आहे</string>
<string name="action_add_alarm">अलार्म जोडा</string>
<string name="action_alarm">अलार्म</string>

[values-ms]
<string name="accessibility_date_disabled_repeat">Tarikh dilumpuhkan kerana ulangan aktif</string>
<string name="action_add_alarm">Tambah penggera</string>
<string name="action_alarm">Penggera</string>

[values-mt]
<string name="accessibility_date_disabled_repeat">Id-data hija diżattivata minħabba li r-repetizzjoni hija attiva</string>
<string name="action_add_alarm">Żid allarm</string>
<string name="action_alarm">Allarm</string>

[values-my]
<string name="accessibility_date_disabled_repeat">ထပ်ခါတလဲလဲ လုပ်ဆောင်နေသဖြင့် ရက်စွဲကို ပိတ်ထားသည်</string>
<string name="action_add_alarm">နှိုးစက်ထည့်ရန်</string>
<string name="action_alarm">နှိုးစက်</string>

[values-nb]
<string name="accessibility_date_disabled_repeat">Dato er deaktivert fordi gjentakelse er aktiv</string>
<string name="action_add_alarm">Legg til alarm</string>
<string name="action_alarm">Alarm</string>

[values-ne]
<string name="accessibility_date_disabled_repeat">दोहोर्‍याइ सक्रिय भएकाले मिति असक्षम छ</string>
<string name="action_add_alarm">अलार्म थप्नुहोस्</string>
<string name="action_alarm">अलार्म</string>

[values-nl]
<string name="accessibility_date_disabled_repeat">Datum is uitgeschakeld omdat herhalen actief is</string>
<string name="action_add_alarm">Alarm toevoegen</string>
<string name="action_alarm">Alarm</string>

[values-nn]
<string name="accessibility_date_disabled_repeat">Dato er deaktivert fordi gjentakelse er aktiv</string>
<string name="action_add_alarm">Legg til alarm</string>
<string name="action_alarm">Alarm</string>

[values-or]
<string name="accessibility_date_disabled_repeat">ପୁନରାବୃତ୍ତି ସକ୍ରିୟ ଥିବାରୁ ତାରିଖ ଅକ୍ଷମ ଅଛି</string>
<string name="action_add_alarm">ଆଲାର୍ମ ଯୋଡ଼ନ୍ତୁ</string>
<string name="action_alarm">ଆଲାର୍ମ</string>

[values-pa]
<string name="accessibility_date_disabled_repeat">ਦੁਹਰਾਓ ਕਿਰਿਆਸ਼ੀਲ ਹੋਣ ਕਾਰਨ ਤਾਰੀਖ਼ ਅਯੋਗ ਹੈ</string>
<string name="action_add_alarm">ਅਲਾਰਮ ਸ਼ਾਮਲ ਕਰੋ</string>
<string name="action_alarm">ਅਲਾਰਮ</string>

[values-pl]
<string name="accessibility_date_disabled_repeat">Data jest wyłączona, ponieważ powtarzanie jest aktywne</string>
<string name="action_add_alarm">Dodaj alarm</string>
<string name="action_alarm">Alarm</string>

[values-ps]
<string name="accessibility_date_disabled_repeat">نېټه غیر فعاله ده ځکه چې تکرار فعال دی</string>
<string name="action_add_alarm">الارم اضافه کړئ</string>
<string name="action_alarm">الارم</string>

[values-pt]
<string name="accessibility_date_disabled_repeat">A data está desativada porque a repetição está ativa</string>
<string name="action_add_alarm">Adicionar alarme</string>
<string name="action_alarm">Alarme</string>

[values-pt-rBR]
<string name="accessibility_date_disabled_repeat">A data está desativada porque a repetição está ativa</string>
<string name="action_add_alarm">Adicionar alarme</string>
<string name="action_alarm">Alarme</string>

[values-rm]
<string name="accessibility_date_disabled_repeat">La data è deactivada perquai che la repetiziun è activa</string>
<string name="action_add_alarm">Agiuntar alarma</string>
<string name="action_alarm">Alarma</string>

[values-ro]
<string name="accessibility_date_disabled_repeat">Data este dezactivată deoarece repetarea este activă</string>
<string name="action_add_alarm">Adaugă alarmă</string>
<string name="action_alarm">Alarmă</string>

[values-ru]
<string name="accessibility_date_disabled_repeat">Дата отключена, так как включён повтор</string>
<string name="action_add_alarm">Добавить будильник</string>
<string name="action_alarm">Будильник</string>

[values-si]
<string name="accessibility_date_disabled_repeat">පුනරාවර්තනය සක්‍රිය බැවින් දිනය අබල කර ඇත</string>
<string name="action_add_alarm">අනතුරු ඇඟවීම එක් කරන්න</string>
<string name="action_alarm">අනතුරු ඇඟවීම</string>

[values-sk]
<string name="accessibility_date_disabled_repeat">Dátum je zakázaný, pretože je aktívne opakovanie</string>
<string name="action_add_alarm">Pridať budík</string>
<string name="action_alarm">Budík</string>

[values-sl]
<string name="accessibility_date_disabled_repeat">Datum je onemogočen, ker je ponavljanje aktivno</string>
<string name="action_add_alarm">Dodaj alarm</string>
<string name="action_alarm">Alarm</string>

[values-sq]
<string name="accessibility_date_disabled_repeat">Data është çaktivizuar sepse përsëritja është aktive</string>
<string name="action_add_alarm">Shto alarm</string>
<string name="action_alarm">Alarm</string>

[values-sr]
<string name="accessibility_date_disabled_repeat">Датум је онемогућен јер је понављање активно</string>
<string name="action_add_alarm">Додај аларм</string>
<string name="action_alarm">Аларм</string>

[values-sv]
<string name="accessibility_date_disabled_repeat">Datum är inaktiverat eftersom upprepning är aktiv</string>
<string name="action_add_alarm">Lägg till larm</string>
<string name="action_alarm">Larm</string>

[values-sw]
<string name="accessibility_date_disabled_repeat">Tarehe imezimwa kwa sababu kurudia kunatumika</string>
<string name="action_add_alarm">Ongeza kengele</string>
<string name="action_alarm">Kengele</string>

[values-ta]
<string name="accessibility_date_disabled_repeat">மீண்டும் செய்வது செயலில் இருப்பதால் தேதி முடக்கப்பட்டுள்ளது</string>
<string name="action_add_alarm">அலாரம் சேர்</string>
<string name="action_alarm">அலாரம்</string>

[values-te]
<string name="accessibility_date_disabled_repeat">పునరావృతం సక్రియంగా ఉన్నందున తేదీ నిలిపివేయబడింది</string>
<string name="action_add_alarm">అలారం జోడించు</string>
<string name="action_alarm">అలారం</string>

[values-th]
<string name="accessibility_date_disabled_repeat">ปิดใช้งานวันที่เนื่องจากเปิดใช้งานการทำซ้ำอยู่</string>
<string name="action_add_alarm">เพิ่มการแจ้งเตือน</string>
<string name="action_alarm">การแจ้งเตือน</string>

[values-tr]
<string name="accessibility_date_disabled_repeat">Tekrarlama etkin olduğu için tarih devre dışı</string>
<string name="action_add_alarm">Alarm ekle</string>
<string name="action_alarm">Alarm</string>

[values-uk]
<string name="accessibility_date_disabled_repeat">Дату вимкнено, оскільки активний повтор</string>
<string name="action_add_alarm">Додати будильник</string>
<string name="action_alarm">Будильник</string>

[values-ur]
<string name="accessibility_date_disabled_repeat">تکرار فعال ہونے کی وجہ سے تاریخ غیر فعال ہے</string>
<string name="action_add_alarm">الارم شامل کریں</string>
<string name="action_alarm">الارم</string>

[values-uz]
<string name="accessibility_date_disabled_repeat">Takrorlash faol bo‘lgani sababli sana o‘chirilgan</string>
<string name="action_add_alarm">Signal qo‘shish</string>
<string name="action_alarm">Signal</string>

[values-vi]
<string name="accessibility_date_disabled_repeat">Ngày bị tắt vì chế độ lặp lại đang bật</string>
<string name="action_add_alarm">Thêm báo thức</string>
<string name="action_alarm">Báo thức</string>

[values-xh]
<string name="accessibility_date_disabled_repeat">Umhla uvaliwe kuba ukuphinda kuyasebenza</string>
<string name="action_add_alarm">Yongeza i-alam</string>
<string name="action_alarm">I-alam</string>

[values-yi]
<string name="accessibility_date_disabled_repeat">דאַטע איז פֿאַרקריפּלט ווײַל איבערחזרן איז אַקטיוו</string>
<string name="action_add_alarm">צוגעבן אַלאַרם</string>
<string name="action_alarm">אַלאַרם</string>

[values-yo]
<string name="accessibility_date_disabled_repeat">A ti mu ọjọ́ kúrò nítorí pé àtúnpè ń ṣiṣẹ́</string>
<string name="action_add_alarm">Fi ìtanijì kún un</string>
<string name="action_alarm">Ìtanijì</string>

[values-zh-rCN]
<string name="accessibility_date_disabled_repeat">由于重复处于启用状态，日期已禁用</string>
<string name="action_add_alarm">添加闹钟</string>
<string name="action_alarm">闹钟</string>

[values-zh-rHK]
<string name="accessibility_date_disabled_repeat">由於重複處於啟用狀態，日期已停用</string>
<string name="action_add_alarm">新增鬧鐘</string>
<string name="action_alarm">鬧鐘</string>

[values-zh-rTW]
<string name="accessibility_date_disabled_repeat">由於重複處於啟用狀態，日期已停用</string>
<string name="action_add_alarm">新增鬧鐘</string>
<string name="action_alarm">鬧鐘</string>

[values-zu]
<string name="accessibility_date_disabled_repeat">Idethi ikhutshaziwe ngoba ukuphindaphinda kuyasebenza</string>
<string name="action_add_alarm">Engeza i-alamu</string>
<string name="action_alarm">I-alamu</string>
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