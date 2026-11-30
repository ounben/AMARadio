import os
import re

translations_data = """
[values-af]
<string name="accessibility_playlist_export">Voer %1$s uit</string>
<string name="action_replace">Vervang</string>
<string name="favorite_list_export">Voer snitlys uit</string>
<string name="favorite_list_import">Voer snitlys in</string>
<string name="favorite_list_import_copy">Voer in as kopie</string>
<string name="favorite_list_import_exists_message">Die snitlys \"%1$s\" bestaan reeds. Wil jy dit vervang of as \'n nuwe kopie invoer?</string>
<string name="favorite_list_import_exists_title">Snitlys bestaan reeds</string>
<string name="favorite_list_import_target_message">%1$d stasies gevind. Voer in na Alle gunstelinge of as \'n nuwe snitlys?</string>
<string name="favorite_list_imported_default_name">Ingevoerde snitlys</string>
<string name="notify_playlist_imported">\"%1$s\" ingevoer (%2$d stasies)</string>

[values-am]
<string name="accessibility_playlist_export">%1$s ን ወደ ውጭ ላክ</string>
<string name="action_replace">ተካ</string>
<string name="favorite_list_export">አጫዋች ዝርዝር ወደ ውጭ ላክ</string>
<string name="favorite_list_import">አጫዋች ዝርዝር አስመጣ</string>
<string name="favorite_list_import_copy">እንደ ቅጂ አስመጣ</string>
<string name="favorite_list_import_exists_message">አጫዋች ዝርዝሩ \"%1$s\" አስቀድሞ አለ። ልትተካው ወይም እንደ አዲስ ቅጂ ልታስመጣው ትፈልጋለህ?</string>
<string name="favorite_list_import_exists_title">አጫዋች ዝርዝር አስቀድሞ አለ</string>
<string name="favorite_list_import_target_message">%1$d ጣቢያዎች ተገኝተዋል። ወደ ሁሉም ተወዳጆች ይመጡ ወይስ እንደ አዲስ አጫዋች ዝርዝር?</string>
<string name="favorite_list_imported_default_name">የገባ አጫዋች ዝርዝር</string>
<string name="notify_playlist_imported">\"%1$s\" ገብቷል (%2$d ጣቢያዎች)</string>

[values-ar]
<string name="accessibility_playlist_export">تصدير %1$s</string>
<string name="action_replace">استبدال</string>
<string name="favorite_list_export">تصدير قائمة التشغيل</string>
<string name="favorite_list_import">استيراد قائمة التشغيل</string>
<string name="favorite_list_import_copy">استيراد كنسخة</string>
<string name="favorite_list_import_exists_message">قائمة التشغيل \"%1$s\" موجودة بالفعل. هل تريد استبدالها أم استيرادها كنسخة جديدة؟</string>
<string name="favorite_list_import_exists_title">قائمة التشغيل موجودة بالفعل</string>
<string name="favorite_list_import_target_message">تم العثور على %1$d محطة. هل تريد الاستيراد إلى كل المفضلة أم كقائمة تشغيل جديدة؟</string>
<string name="favorite_list_imported_default_name">قائمة تشغيل مستوردة</string>
<string name="notify_playlist_imported">تم استيراد \"%1$s\" (%2$d محطة)</string>

[values-as]
<string name="accessibility_playlist_export">%1$s ৰপ্তানি কৰক</string>
<string name="action_replace">সলাই দিয়ক</string>
<string name="favorite_list_export">প্লেলিষ্ট ৰপ্তানি কৰক</string>
<string name="favorite_list_import">প্লেলিষ্ট আমদানি কৰক</string>
<string name="favorite_list_import_copy">কপি হিচাপে আমদানি কৰক</string>
<string name="favorite_list_import_exists_message">প্লেলিষ্ট \"%1$s\" ইতিমধ্যে আছে। আপুনি ইয়াক সলাই নতুন কপি হিচাপে আমদানি কৰিব বিচাৰে নেকি?</string>
<string name="favorite_list_import_exists_title">প্লেলিষ্ট ইতিমধ্যে আছে</string>
<string name="favorite_list_import_target_message">%1$d টা ষ্টেচন পোৱা গ\'ল। সকলো প্ৰিয়ত নে নতুন প্লেলিষ্ট হিচাপে আমদানি কৰিব?</string>
<string name="favorite_list_imported_default_name">আমদানি কৰা প্লেলিষ্ট</string>
<string name="notify_playlist_imported">\"%1$s\" আমদানি কৰা হ\'ল (%2$d টা ষ্টেচন)</string>

[values-az]
<string name="accessibility_playlist_export">%1$s ixrac et</string>
<string name="action_replace">Əvəz et</string>
<string name="favorite_list_export">Pleylist ixrac et</string>
<string name="favorite_list_import">Pleylist idxal et</string>
<string name="favorite_list_import_copy">Kopya kimi idxal et</string>
<string name="favorite_list_import_exists_message">\"%1$s\" pleylisti artıq mövcuddur. Əvəz edilsin, yoxsa yeni nüsxə kimi idxal olunsun?</string>
<string name="favorite_list_import_exists_title">Pleylist artıq mövcuddur</string>
<string name="favorite_list_import_target_message">%1$d stansiya tapıldı. Bütün sevimlilərə, yoxsa yeni pleylist kimi idxal olunsun?</string>
<string name="favorite_list_imported_default_name">İdxal edilmiş pleylist</string>
<string name="notify_playlist_imported">\"%1$s\" idxal edildi (%2$d stansiya)</string>

[values-be]
<string name="accessibility_playlist_export">Экспартаваць %1$s</string>
<string name="action_replace">Замяніць</string>
<string name="favorite_list_export">Экспартаваць плэйліст</string>
<string name="favorite_list_import">Імпартаваць плэйліст</string>
<string name="favorite_list_import_copy">Імпартаваць як копію</string>
<string name="favorite_list_import_exists_message">Плэйліст \"%1$s\" ужо існуе. Замяніць яго ці імпартаваць як новую копію?</string>
<string name="favorite_list_import_exists_title">Плэйліст ужо існуе</string>
<string name="favorite_list_import_target_message">Знойдзена станцый: %1$d. Імпартаваць ва ўсе абраныя або як новы плэйліст?</string>
<string name="favorite_list_imported_default_name">Імпартаваны плэйліст</string>
<string name="notify_playlist_imported">Імпартавана \"%1$s\" (станцый: %2$d)</string>

[values-bg]
<string name="accessibility_playlist_export">Експортиране на %1$s</string>
<string name="action_replace">Замяна</string>
<string name="favorite_list_export">Експортиране на плейлист</string>
<string name="favorite_list_import">Импортиране на плейлист</string>
<string name="favorite_list_import_copy">Импортиране като копие</string>
<string name="favorite_list_import_exists_message">Плейлистът \"%1$s\" вече съществува. Искате ли да го замените или да го импортирате като ново копие?</string>
<string name="favorite_list_import_exists_title">Плейлистът вече съществува</string>
<string name="favorite_list_import_target_message">Открити са %1$d станции. Импортиране във Всички любими или като нов плейлист?</string>
<string name="favorite_list_imported_default_name">Импортиран плейлист</string>
<string name="notify_playlist_imported">Импортиран \"%1$s\" (%2$d станции)</string>

[values-bn]
<string name="accessibility_playlist_export">%1$s রপ্তানি করুন</string>
<string name="action_replace">প্রতিস্থাপন করুন</string>
<string name="favorite_list_export">প্লেলিস্ট রপ্তানি করুন</string>
<string name="favorite_list_import">প্লেলিস্ট আমদানি করুন</string>
<string name="favorite_list_import_copy">কপি হিসেবে আমদানি করুন</string>
<string name="favorite_list_import_exists_message">\"%1$s\" প্লেলিস্ট ইতিমধ্যেই বিদ্যমান। আপনি কি এটি প্রতিস্থাপন করতে চান নাকি নতুন কপি হিসেবে আমদানি করতে চান?</string>
<string name="favorite_list_import_exists_title">প্লেলিস্ট ইতিমধ্যেই বিদ্যমান</string>
<string name="favorite_list_import_target_message">%1$dটি স্টেশন পাওয়া গেছে। সব পছন্দে নাকি নতুন প্লেলিস্ট হিসেবে আমদানি করবেন?</string>
<string name="favorite_list_imported_default_name">আমদানি করা প্লেলিস্ট</string>
<string name="notify_playlist_imported">\"%1$s\" আমদানি করা হয়েছে (%2$dটি স্টেশন)</string>

[values-bs]
<string name="accessibility_playlist_export">Izvezi %1$s</string>
<string name="action_replace">Zamijeni</string>
<string name="favorite_list_export">Izvezi plejlistu</string>
<string name="favorite_list_import">Uvezi plejlistu</string>
<string name="favorite_list_import_copy">Uvezi kao kopiju</string>
<string name="favorite_list_import_exists_message">Plejlista \"%1$s\" već postoji. Želite li je zamijeniti ili uvesti kao novu kopiju?</string>
<string name="favorite_list_import_exists_title">Plejlista već postoji</string>
<string name="favorite_list_import_target_message">Pronađeno stanica: %1$d. Uvesti u Sve favorite ili kao novu plejlistu?</string>
<string name="favorite_list_imported_default_name">Uvezena plejlista</string>
<string name="notify_playlist_imported">Uvezeno \"%1$s\" (stanica: %2$d)</string>

[values-ca]
<string name="accessibility_playlist_export">Exporta %1$s</string>
<string name="action_replace">Substitueix</string>
<string name="favorite_list_export">Exporta la llista de reproducció</string>
<string name="favorite_list_import">Importa la llista de reproducció</string>
<string name="favorite_list_import_copy">Importa com a còpia</string>
<string name="favorite_list_import_exists_message">La llista de reproducció \"%1$s\" ja existeix. Vols substituir-la o importar-la com a còpia nova?</string>
<string name="favorite_list_import_exists_title">La llista de reproducció ja existeix</string>
<string name="favorite_list_import_target_message">S\'han trobat %1$d emissores. Vols importar-les a Tots els preferits o com a llista de reproducció nova?</string>
<string name="favorite_list_imported_default_name">Llista de reproducció importada</string>
<string name="notify_playlist_imported">S\'ha importat \"%1$s\" (%2$d emissores)</string>

[values-cs]
<string name="accessibility_playlist_export">Exportovat %1$s</string>
<string name="action_replace">Nahradit</string>
<string name="favorite_list_export">Exportovat seznam skladeb</string>
<string name="favorite_list_import">Importovat seznam skladeb</string>
<string name="favorite_list_import_copy">Importovat jako kopii</string>
<string name="favorite_list_import_exists_message">Seznam skladeb \"%1$s\" již existuje. Chcete jej nahradit nebo importovat jako novou kopii?</string>
<string name="favorite_list_import_exists_title">Seznam skladeb již existuje</string>
<string name="favorite_list_import_target_message">Nalezeno stanic: %1$d. Importovat do Všech oblíbených nebo jako nový seznam skladeb?</string>
<string name="favorite_list_imported_default_name">Importovaný seznam skladeb</string>
<string name="notify_playlist_imported">Importováno \"%1$s\" (stanic: %2$d)</string>

[values-da]
<string name="accessibility_playlist_export">Eksporter %1$s</string>
<string name="action_replace">Erstat</string>
<string name="favorite_list_export">Eksporter afspilningsliste</string>
<string name="favorite_list_import">Importer afspilningsliste</string>
<string name="favorite_list_import_copy">Importer som kopi</string>
<string name="favorite_list_import_exists_message">Afspilningslisten \"%1$s\" findes allerede. Vil du erstatte den eller importere den som en ny kopi?</string>
<string name="favorite_list_import_exists_title">Afspilningslisten findes allerede</string>
<string name="favorite_list_import_target_message">Fandt %1$d stationer. Importer til Alle favoritter eller som en ny afspilningsliste?</string>
<string name="favorite_list_imported_default_name">Importeret afspilningsliste</string>
<string name="notify_playlist_imported">Importerede \"%1$s\" (%2$d stationer)</string>

[values-de]
<string name="accessibility_playlist_export">%1$s exportieren</string>
<string name="action_replace">Ersetzen</string>
<string name="favorite_list_export">Playlist exportieren</string>
<string name="favorite_list_import">Playlist importieren</string>
<string name="favorite_list_import_copy">Als Kopie importieren</string>
<string name="favorite_list_import_exists_message">Die Playlist „%1$s“ existiert bereits. Möchten Sie sie ersetzen oder als neue Kopie importieren?</string>
<string name="favorite_list_import_exists_title">Playlist existiert bereits</string>
<string name="favorite_list_import_target_message">%1$d Sender gefunden. In alle Favoriten oder als neue Playlist importieren?</string>
<string name="favorite_list_imported_default_name">Importierte Playlist</string>
<string name="notify_playlist_imported">„%1$s“ importiert (%2$d Sender)</string>

[values-el]
<string name="accessibility_playlist_export">Εξαγωγή %1$s</string>
<string name="action_replace">Αντικατάσταση</string>
<string name="favorite_list_export">Εξαγωγή λίστας αναπαραγωγής</string>
<string name="favorite_list_import">Εισαγωγή λίστας αναπαραγωγής</string>
<string name="favorite_list_import_copy">Εισαγωγή ως αντίγραφο</string>
<string name="favorite_list_import_exists_message">Η λίστα αναπαραγωγής \"%1$s\" υπάρχει ήδη. Θέλετε να αντικατασταθεί ή να εισαχθεί ως νέο αντίγραφο;</string>
<string name="favorite_list_import_exists_title">Η λίστα αναπαραγωγής υπάρχει ήδη</string>
<string name="favorite_list_import_target_message">Βρέθηκαν %1$d σταθμοί. Εισαγωγή σε Όλα τα αγαπημένα ή ως νέα λίστα αναπαραγωγής;</string>
<string name="favorite_list_imported_default_name">Εισαγόμενη λίστα αναπαραγωγής</string>
<string name="notify_playlist_imported">Εισήχθη το \"%1$s\" (%2$d σταθμοί)</string>

[values-es]
<string name="accessibility_playlist_export">Exportar %1$s</string>
<string name="action_replace">Reemplazar</string>
<string name="favorite_list_export">Exportar lista de reproducción</string>
<string name="favorite_list_import">Importar lista de reproducción</string>
<string name="favorite_list_import_copy">Importar como copia</string>
<string name="favorite_list_import_exists_message">La lista de reproducción \"%1$s\" ya existe. ¿Deseas reemplazarla o importarla como una copia nueva?</string>
<string name="favorite_list_import_exists_title">La lista de reproducción ya existe</string>
<string name="favorite_list_import_target_message">Se encontraron %1$d emisoras. ¿Importar a Todos los favoritos o como una nueva lista de reproducción?</string>
<string name="favorite_list_imported_default_name">Lista de reproducción importada</string>
<string name="notify_playlist_imported">Se importó \"%1$s\" (%2$d emisoras)</string>

[values-et]
<string name="accessibility_playlist_export">Ekspordi %1$s</string>
<string name="action_replace">Asenda</string>
<string name="favorite_list_export">Ekspordi esitusloend</string>
<string name="favorite_list_import">Impordi esitusloend</string>
<string name="favorite_list_import_copy">Impordi koopiana</string>
<string name="favorite_list_import_exists_message">Esitusloend \"%1$s\" on juba olemas. Kas soovid selle asendada või uue koopiana importida?</string>
<string name="favorite_list_import_exists_title">Esitusloend on juba olemas</string>
<string name="favorite_list_import_target_message">Leiti %1$d jaama. Kas importida jaotisse Kõik lemmikud või uue esitusloendina?</string>
<string name="favorite_list_imported_default_name">Imporditud esitusloend</string>
<string name="notify_playlist_imported">Imporditi \"%1$s\" (%2$d jaama)</string>

[values-eu]
<string name="accessibility_playlist_export">Esportatu %1$s</string>
<string name="action_replace">Ordezkatu</string>
<string name="favorite_list_export">Esportatu erreprodukzio-zerrenda</string>
<string name="favorite_list_import">Inportatu erreprodukzio-zerrenda</string>
<string name="favorite_list_import_copy">Inportatu kopia gisa</string>
<string name="favorite_list_import_exists_message">\"%1$s\" erreprodukzio-zerrenda lehendik dago. Ordezkatu edo kopia berri gisa inportatu nahi duzu?</string>
<string name="favorite_list_import_exists_title">Erreprodukzio-zerrenda lehendik dago</string>
<string name="favorite_list_import_target_message">%1$d irrati aurkitu dira. Gogoko guztietan inportatu ala erreprodukzio-zerrenda berri gisa?</string>
<string name="favorite_list_imported_default_name">Inportatutako erreprodukzio-zerrenda</string>
<string name="notify_playlist_imported">\"%1$s\" inportatu da (%2$d irrati)</string>

[values-fa]
<string name="accessibility_playlist_export">برون‌بری %1$s</string>
<string name="action_replace">جایگزین کردن</string>
<string name="favorite_list_export">برون‌بری لیست پخش</string>
<string name="favorite_list_import">درون‌ریزی لیست پخش</string>
<string name="favorite_list_import_copy">درون‌ریزی به عنوان نسخه کپی</string>
<string name="favorite_list_import_exists_message">لیست پخش «%1$s» از قبل وجود دارد. می‌خواهید جایگزین شود یا به عنوان یک نسخه جدید درون‌ریزی شود؟</string>
<string name="favorite_list_import_exists_title">لیست پخش از قبل وجود دارد</string>
<string name="favorite_list_import_target_message">%1$d ایستگاه پیدا شد. در همه علاقه‌مندی‌ها یا به عنوان لیست پخش جدید درون‌ریزی شود؟</string>
<string name="favorite_list_imported_default_name">لیست پخش درون‌ریزی‌شده</string>
<string name="notify_playlist_imported">«%1$s» درون‌ریزی شد (%2$d ایستگاه)</string>

[values-fi]
<string name="accessibility_playlist_export">Vie %1$s</string>
<string name="action_replace">Korvaa</string>
<string name="favorite_list_export">Vie soittolista</string>
<string name="favorite_list_import">Tuo soittolista</string>
<string name="favorite_list_import_copy">Tuo kopiona</string>
<string name="favorite_list_import_exists_message">Soittolista \"%1$s\" on jo olemassa. Haluatko korvata sen vai tuoda sen uutena kopiona?</string>
<string name="favorite_list_import_exists_title">Soittolista on jo olemassa</string>
<string name="favorite_list_import_target_message">Löytyi %1$d asemaa. Tuodaanko Kaikki suosikit -kansioon vai uutena soittolistana?</string>
<string name="favorite_list_imported_default_name">Tuotu soittolista</string>
<string name="notify_playlist_imported">Tuotiin \"%1$s\" (%2$d asemaa)</string>

[values-fil]
<string name="accessibility_playlist_export">I-export ang %1$s</string>
<string name="action_replace">Palitan</string>
<string name="favorite_list_export">I-export ang playlist</string>
<string name="favorite_list_import">I-import ang playlist</string>
<string name="favorite_list_import_copy">I-import bilang kopya</string>
<string name="favorite_list_import_exists_message">Mayroon nang playlist na \"%1$s\". Gusto mo ba itong palitan o i-import bilang bagong kopya?</string>
<string name="favorite_list_import_exists_title">Mayroon nang playlist</string>
<string name="favorite_list_import_target_message">Nakakita ng %1$d istasyon. I-import sa Lahat ng paborito o bilang bagong playlist?</string>
<string name="favorite_list_imported_default_name">Na-import na playlist</string>
<string name="notify_playlist_imported">Na-import ang \"%1$s\" (%2$d istasyon)</string>

[values-fr]
<string name="accessibility_playlist_export">Exporter %1$s</string>
<string name="action_replace">Remplacer</string>
<string name="favorite_list_export">Exporter la playlist</string>
<string name="favorite_list_import">Importer une playlist</string>
<string name="favorite_list_import_copy">Importer comme copie</string>
<string name="favorite_list_import_exists_message">La playlist « %1$s » existe déjà. Voulez-vous la remplacer ou l\'importer comme nouvelle copie ?</string>
<string name="favorite_list_import_exists_title">La playlist existe déjà</string>
<string name="favorite_list_import_target_message">%1$d stations trouvées. Importer dans Tous les favoris ou comme nouvelle playlist ?</string>
<string name="favorite_list_imported_default_name">Playlist importée</string>
<string name="notify_playlist_imported">« %1$s » importée (%2$d stations)</string>

[values-ga]
<string name="accessibility_playlist_export">Easpórtáil %1$s</string>
<string name="action_replace">Ionadaigh</string>
<string name="favorite_list_export">Easpórtáil seinmliosta</string>
<string name="favorite_list_import">Iompórtáil seinmliosta</string>
<string name="favorite_list_import_copy">Iompórtáil mar chóip</string>
<string name="favorite_list_import_exists_message">Tá an seinmliosta \"%1$s\" ann cheana. Ar mhaith leat é a athchur nó a iompórtáil mar chóip nua?</string>
<string name="favorite_list_import_exists_title">Tá seinmliosta ann cheana</string>
<string name="favorite_list_import_target_message">Aimsíodh %1$d stáisiún. Iompórtáil isteach i gCeanáin Uile nó mar sheinmliosta nua?</string>
<string name="favorite_list_imported_default_name">Seinmliosta iompórtáilte</string>
<string name="notify_playlist_imported">Iompórtáladh \"%1$s\" (%2$d stáisiún)</string>

[values-gl]
<string name="accessibility_playlist_export">Exportar %1$s</string>
<string name="action_replace">Substituír</string>
<string name="favorite_list_export">Exportar lista de reprodución</string>
<string name="favorite_list_import">Importar lista de reprodución</string>
<string name="favorite_list_import_copy">Importar como copia</string>
<string name="favorite_list_import_exists_message">A lista de reprodución \"%1$s\" xa existe. Queres substituíla ou importala como unha copia nova?</string>
<string name="favorite_list_import_exists_title">A lista de reprodución xa existe</string>
<string name="favorite_list_import_target_message">Atopáronse %1$d emisoras. Importar a Todos os favoritos ou como unha nova lista de reprodución?</string>
<string name="favorite_list_imported_default_name">Lista de reprodución importada</string>
<string name="notify_playlist_imported">Importouse \"%1$s\" (%2$d emisoras)</string>

[values-gu]
<string name="accessibility_playlist_export">%1$s નિકાસ કરો</string>
<string name="action_replace">બદલો</string>
<string name="favorite_list_export">પ્લેલિસ્ટ નિકાસ કરો</string>
<string name="favorite_list_import">પ્લેલિસ્ટ આયાત કરો</string>
<string name="favorite_list_import_copy">નકલ તરીકે આયાત કરો</string>
<string name="favorite_list_import_exists_message">પ્લેલિસ્ટ \"%1$s\" પહેલેથી જ અસ્તિત્વમાં છે. શું તમે તેને બદલવા માંગો છો અથવા નવી નકલ તરીકે આયાત કરવા માંગો છો?</string>
<string name="favorite_list_import_exists_title">પ્લેલિસ્ટ પહેલેથી જ અસ્તિત્વમાં છે</string>
<string name="favorite_list_import_target_message">%1$d સ્ટેશનો મળ્યા. બધા મનપસંદમાં અથવા નવી પ્લેલિસ્ટ તરીકે આયાત કરવું છે?</string>
<string name="favorite_list_imported_default_name">આયાત કરેલી પ્લેલિસ્ટ</string>
<string name="notify_playlist_imported">\"%1$s\" આયાત કરી (%2$d સ્ટેશનો)</string>

[values-ha]
<string name="accessibility_playlist_export">Fitar da %1$s</string>
<string name="action_replace">Sauya</string>
<string name="favorite_list_export">Fitar da jerin waƙoƙi</string>
<string name="favorite_list_import">Shigo da jerin waƙoƙi</string>
<string name="favorite_list_import_copy">Shigo da shi a matsayin kwafi</string>
<string name="favorite_list_import_exists_message">Jerin waƙoƙi \"%1$s\" ya riga ya wanzu. Kuna son maye gurbinsa ko shigo da shi a matsayin sabon kwafi?</string>
<string name="favorite_list_import_exists_title">Jerin waƙoƙi ya riga ya wanzu</string>
<string name="favorite_list_import_target_message">An sami tashoshi %1$d. Shigo da su cikin Duk waɗanda aka fi so ko a matsayin sabon jerin waƙoƙi?</string>
<string name="favorite_list_imported_default_name">Jerin waƙoƙi da aka shigo da shi</string>
<string name="notify_playlist_imported">An shigo da \"%1$s\" (tashoshi %2$d)</string>

[values-he]
<string name="accessibility_playlist_export">ייצא את %1$s</string>
<string name="action_replace">החלף</string>
<string name="favorite_list_export">ייצא רשימת השמעה</string>
<string name="favorite_list_import">ייבא רשימת השמעה</string>
<string name="favorite_list_import_copy">ייבא כעותק</string>
<string name="favorite_list_import_exists_message">רשימת ההשמעה \"%1$s\" כבר קיימת. האם ברצונך להחליף אותה או לייבא אותה כעותק חדש?</string>
<string name="favorite_list_import_exists_title">רשימת השמעה כבר קיימת</string>
<string name="favorite_list_import_target_message">נמצאו %1$d תחנות. לייבא לכל המועדפים או כרשימת השמעה חדשה?</string>
<string name="favorite_list_imported_default_name">רשימת השמעה מיובאת</string>
<string name="notify_playlist_imported">\"%1$s\" יובאה (%2$d תחנות)</string>

[values-hi]
<string name="accessibility_playlist_export">%1$s निर्यात करें</string>
<string name="action_replace">बदलें</string>
<string name="favorite_list_export">प्लेलिस्ट निर्यात करें</string>
<string name="favorite_list_import">प्लेलिस्ट आयात करें</string>
<string name="favorite_list_import_copy">प्रतिलिपि के रूप में आयात करें</string>
<string name="favorite_list_import_exists_message">प्लेलिस्ट \"%1$s\" पहले से मौजूद है। क्या आप इसे बदलना चाहते हैं या नई प्रति के रूप में आयात करना चाहते हैं?</string>
<string name="favorite_list_import_exists_title">प्लेलिस्ट पहले से मौजूद है</string>
<string name="favorite_list_import_target_message">%1$d स्टेशन मिले। सभी पसंदीदा में आयात करें या नई प्लेलिस्ट के रूप में?</string>
<string name="favorite_list_imported_default_name">आयातित प्लेलिस्ट</string>
<string name="notify_playlist_imported">\"%1$s\" आयातित (%2$d स्टेशन)</string>

[values-hr]
<string name="accessibility_playlist_export">Izvezi %1$s</string>
<string name="action_replace">Zamijeni</string>
<string name="favorite_list_export">Izvezi popis za reprodukciju</string>
<string name="favorite_list_import">Uvezi popis za reprodukciju</string>
<string name="favorite_list_import_copy">Uvezi kao kopiju</string>
<string name="favorite_list_import_exists_message">Popis za reprodukciju \"%1$s\" već postoji. Želite li ga zamijeniti ili uvesti kao novu kopiju?</string>
<string name="favorite_list_import_exists_title">Popis za reprodukciju već postoji</string>
<string name="favorite_list_import_target_message">Pronađeno postaja: %1$d. Uvesti u Sve favorite ili kao novi popis za reprodukciju?</string>
<string name="favorite_list_imported_default_name">Uvezeni popis za reprodukciju</string>
<string name="notify_playlist_imported">Uvezeno \"%1$s\" (postaja: %2$d)</string>

[values-hu]
<string name="accessibility_playlist_export">%1$s exportálása</string>
<string name="action_replace">Csere</string>
<string name="favorite_list_export">Lejátszási lista exportálása</string>
<string name="favorite_list_import">Lejátszási lista importálása</string>
<string name="favorite_list_import_copy">Importálás másolatként</string>
<string name="favorite_list_import_exists_message">A(z) \"%1$s\" lejátszási lista már létezik. Le szeretné cserélni, vagy új másolatként importálja?</string>
<string name="favorite_list_import_exists_title">A lejátszási lista már létezik</string>
<string name="favorite_list_import_target_message">%1$d állomás található. Importálja az Összes kedvenc közé vagy új lejátszási listaként?</string>
<string name="favorite_list_imported_default_name">Importált lejátszási lista</string>
<string name="notify_playlist_imported">\"%1$s\" importálva (%2$d állomás)</string>

[values-hy]
<string name="accessibility_playlist_export">Արտահանել %1$s</string>
<string name="action_replace">Փոխարինել</string>
<string name="favorite_list_export">Արտահանել երգացանկը</string>
<string name="favorite_list_import">Ներմուծել երգացանկը</string>
<string name="favorite_list_import_copy">Ներմուծել որպես պատճեն</string>
<string name="favorite_list_import_exists_message">«%1$s» երգացանկն արդեն գոյություն ունի։ Ցանկանու՞մ եք փոխարինել այն կամ ներմուծել որպես նոր պատճեն։</string>
<string name="favorite_list_import_exists_title">Երգացանկն արդեն գոյություն ունի</string>
<string name="favorite_list_import_target_message">Գտնվել է %1$d կայան։ Ներմուծե՞լ բոլոր ընտրյալներում, թե՞ որպես նոր երգացանկ։</string>
<string name="favorite_list_imported_default_name">Ներմուծված երգացանկ</string>
<string name="notify_playlist_imported">«%1$s» ներմուծվեց (%2$d կայան)</string>

[values-id]
<string name="accessibility_playlist_export">Ekspor %1$s</string>
<string name="action_replace">Ganti</string>
<string name="favorite_list_export">Ekspor daftar putar</string>
<string name="favorite_list_import">Impor daftar putar</string>
<string name="favorite_list_import_copy">Impor sebagai salinan</string>
<string name="favorite_list_import_exists_message">Daftar putar \"%1$s\" sudah ada. Apakah Anda ingin menggantinya atau mengimpornya sebagai salinan baru?</string>
<string name="favorite_list_import_exists_title">Daftar putar sudah ada</string>
<string name="favorite_list_import_target_message">Ditemukan %1$d stasiun. Impor ke Semua favorit atau sebagai daftar putar baru?</string>
<string name="favorite_list_imported_default_name">Daftar putar yang diimpor</string>
<string name="notify_playlist_imported">\"%1$s\" diimpor (%2$d stasiun)</string>

[values-ig]
<string name="accessibility_playlist_export">Mbupụ %1$s</string>
<string name="action_replace">Dochie</string>
<string name="favorite_list_export">Mbupụ ndepụta ọkpụkpọ</string>
<string name="favorite_list_import">Bubata ndepụta ọkpụkpọ</string>
<string name="favorite_list_import_copy">Bubata dị ka oyiri</string>
<string name="favorite_list_import_exists_message">Ndepụta ọkpụkpọ \"%1$s\" adịlarị. Ị chọrọ idochi ya ma ọ bụ bubata ya dị ka oyiri ọhụrụ?</string>
<string name="favorite_list_import_exists_title">Ndepụta ọkpụkpọ adịlarị</string>
<string name="favorite_list_import_target_message">Achọtara ọdụ %1$d. Bubata n\'ime Ọdụ niile a masịrị ma ọ bụ dị ka ndepụta ọkpụkpọ ọhụrụ?</string>
<string name="favorite_list_imported_default_name">Ndepụta ọkpụkpọ e bubatara</string>
<string name="notify_playlist_imported">E bubatara \"%1$s\" (ọdụ %2$d)</string>

[values-in]
<string name="accessibility_playlist_export">Ekspor %1$s</string>
<string name="action_replace">Ganti</string>
<string name="favorite_list_export">Ekspor daftar putar</string>
<string name="favorite_list_import">Impor daftar putar</string>
<string name="favorite_list_import_copy">Impor sebagai salinan</string>
<string name="favorite_list_import_exists_message">Daftar putar \"%1$s\" sudah ada. Apakah Anda ingin menggantinya atau mengimpornya sebagai salinan baru?</string>
<string name="favorite_list_import_exists_title">Daftar putar sudah ada</string>
<string name="favorite_list_import_target_message">Ditemukan %1$d stasiun. Impor ke Semua favorit atau sebagai daftar putar baru?</string>
<string name="favorite_list_imported_default_name">Daftar putar yang diimpor</string>
<string name="notify_playlist_imported">\"%1$s\" diimpor (%2$d stasiun)</string>

[values-is]
<string name="accessibility_playlist_export">Flytja út %1$s</string>
<string name="action_replace">Skipta út</string>
<string name="favorite_list_export">Flytja út lagalista</string>
<string name="favorite_list_import">Flytja inn lagalista</string>
<string name="favorite_list_import_copy">Flytja inn sem afrit</string>
<string name="favorite_list_import_exists_message">Lagalistinn „%1$s“ er þegar til. Viltu skipta honum út eða flytja hann inn sem nýtt afrit?</string>
<string name="favorite_list_import_exists_title">Lagalisti er þegar til</string>
<string name="favorite_list_import_target_message">Fann %1$d stöðvar. Flytja inn í Öll eftirlæti eða sem nýjan lagalista?</string>
<string name="favorite_list_imported_default_name">Innfluttur lagalisti</string>
<string name="notify_playlist_imported">Flutti inn „%1$s“ (%2$d stöðvar)</string>

[values-it]
<string name="accessibility_playlist_export">Esporta %1$s</string>
<string name="action_replace">Sostituisci</string>
<string name="favorite_list_export">Esporta playlist</string>
<string name="favorite_list_import">Importa playlist</string>
<string name="favorite_list_import_copy">Importa come copia</string>
<string name="favorite_list_import_exists_message">La playlist \"%1$s\" esiste già. Vuoi sostituirla o importarla come nuova copia?</string>
<string name="favorite_list_import_exists_title">La playlist esiste già</string>
<string name="favorite_list_import_target_message">Trovate %1$d stazioni. Importare in Tutti i preferiti o come nuova playlist?</string>
<string name="favorite_list_imported_default_name">Playlist importata</string>
<string name="notify_playlist_imported">\"%1$s\" importata (%2$d stazioni)</string>

[values-iw]
<string name="accessibility_playlist_export">ייצא את %1$s</string>
<string name="action_replace">החלף</string>
<string name="favorite_list_export">ייצא רשימת השמעה</string>
<string name="favorite_list_import">ייבא רשימת השמעה</string>
<string name="favorite_list_import_copy">ייבא כעותק</string>
<string name="favorite_list_import_exists_message">רשימת ההשמעה \"%1$s\" כבר קיימת. האם ברצונך להחליף אותה או לייבא אותה כעותק חדש?</string>
<string name="favorite_list_import_exists_title">רשימת השמעה כבר קיימת</string>
<string name="favorite_list_import_target_message">נמצאו %1$d תחנות. לייבא לכל המועדפים או כרשימת השמעה חדשה?</string>
<string name="favorite_list_imported_default_name">רשימת השמעה מיובאת</string>
<string name="notify_playlist_imported">\"%1$s\" יובאה (%2$d תחנות)</string>

[values-ja]
<string name="accessibility_playlist_export">%1$s をエクスポート</string>
<string name="action_replace">置換</string>
<string name="favorite_list_export">プレイリストをエクスポート</string>
<string name="favorite_list_import">プレイリストをインポート</string>
<string name="favorite_list_import_copy">コピーとしてインポート</string>
<string name="favorite_list_import_exists_message">プレイリスト「%1$s」はすでに存在します。置き換えますか、それとも新しいコピーとしてインポートしますか？</string>
<string name="favorite_list_import_exists_title">プレイリストはすでに存在します</string>
<string name="favorite_list_import_target_message">%1$d 件の放送局が見つかりました。すべてのお気に入りにインポートしますか、それとも新しいプレイリストとしてインポートしますか？</string>
<string name="favorite_list_imported_default_name">インポートされたプレイリスト</string>
<string name="notify_playlist_imported">「%1$s」をインポートしました（%2$d 件の放送局）</string>

[values-ji]
<string name="accessibility_playlist_export">עקספּאָרטירן %1$s</string>
<string name="action_replace">פֿאַרבײַטן</string>
<string name="favorite_list_export">עקספּאָרטירן פּלייליסט</string>
<string name="favorite_list_import">אימפּאָרטירן פּלייליסט</string>
<string name="favorite_list_import_copy">אימפּאָרטירן ווי אַ קאָפּיע</string>
<string name="favorite_list_import_exists_message">די פּלייליסט \"%1$s\" עקסיסטירט שוין. צי ווילט איר זי פֿאַרבײַטן אָדער אימפּאָרטירן ווי אַ נײַע קאָפּיע?</string>
<string name="favorite_list_import_exists_title">פּלייליסט עקסיסטירט שוין</string>
<string name="favorite_list_import_target_message">%1$d סטאַנציעס געפֿונען. אימפּאָרטירן אין אַלע פֿאַוואָריטן אָדער ווי אַ נײַע פּלייליסט?</string>
<string name="favorite_list_imported_default_name">אימפּאָרטירטע פּלייליסט</string>
<string name="notify_playlist_imported">\"%1$s\" אימפּאָרטירט (%2$d סטאַנציעס)</string>

[values-ka]
<string name="accessibility_playlist_export">%1$s-ის ექსპორტი</string>
<string name="action_replace">ჩანაცვლება</string>
<string name="favorite_list_export">დასაკრავი სიის ექსპორტი</string>
<string name="favorite_list_import">დასაკრავი სიის იმპორტი</string>
<string name="favorite_list_import_copy">იმპორტი ასლის სახით</string>
<string name="favorite_list_import_exists_message">დასაკრავი სია \"%1$s\" უკვე არსებობს. გსურთ მისი ჩანაცვლება ან ახალ ასლად იმპორტი?</string>
<string name="favorite_list_import_exists_title">დასაკრავი სია უკვე არსებობს</string>
<string name="favorite_list_import_target_message">ნაპოვნია %1$d სადგური. დაიმპორტდეს ყველა რჩეულში თუ ახალ დასაკრავ სიაში?</string>
<string name="favorite_list_imported_default_name">იმპორტირებული დასაკრავი სია</string>
<string name="notify_playlist_imported">იმპორტირდა \"%1$s\" (%2$d სადგური)</string>

[values-kk]
<string name="accessibility_playlist_export">%1$s экспорттау</string>
<string name="action_replace">Ауыстыру</string>
<string name="favorite_list_export">Ойнату тізімін экспорттау</string>
<string name="favorite_list_import">Ойнату тізімін импорттау</string>
<string name="favorite_list_import_copy">Көшірме ретінде импорттау</string>
<string name="favorite_list_import_exists_message">\"%1$s\" ойнату тізімі бұрыннан бар. Оны ауыстырғыңыз келе ме, әлде жаңа көшірме ретінде импорттағыңыз келе ме?</string>
<string name="favorite_list_import_exists_title">Ойнату тізімі бұрыннан бар</string>
<string name="favorite_list_import_target_message">%1$d станция табылды. Барлық таңдаулыларға немесе жаңа ойнату тізімі ретінде импорттау керек пе?</string>
<string name="favorite_list_imported_default_name">Импортталған ойнату тізімі</string>
<string name="notify_playlist_imported">\"%1$s\" импортталды (%2$d станция)</string>

[values-km]
<string name="accessibility_playlist_export">នាំចេញ %1$s</string>
<string name="action_replace">ជំនួស</string>
<string name="favorite_list_export">នាំចេញបញ្ជីចាក់</string>
<string name="favorite_list_import">នាំចូលបញ្ជីចាក់</string>
<string name="favorite_list_import_copy">នាំចូលជាច្បាប់ចម្លង</string>
<string name="favorite_list_import_exists_message">បញ្ជីចាក់ \"%1$s\" មានរួចហើយ។ តើអ្នកចង់ជំនួសវា ឬនាំចូលជាច្បាប់ចម្លងថ្មី?</string>
<string name="favorite_list_import_exists_title">បញ្ជីចាក់មានរួចហើយ</string>
<string name="favorite_list_import_target_message">រកឃើញស្ថានីយ %1$d ។ នាំចូលទៅក្នុងចំណូលចិត្តទាំងអស់ ឬជាបញ្ជីចាក់ថ្មី?</string>
<string name="favorite_list_imported_default_name">បញ្ជីចាក់ដែលបាននាំចូល</string>
<string name="notify_playlist_imported">បាននាំចូល \"%1$s\" (ស្ថានីយ %2$d)</string>

[values-kn]
<string name="accessibility_playlist_export">%1$s ರಫ್ತು ಮಾಡಿ</string>
<string name="action_replace">ಬದಲಾಯಿಸಿ</string>
<string name="favorite_list_export">ಪ್ಲೇಪಟ್ಟಿ ರಫ್ತು ಮಾಡಿ</string>
<string name="favorite_list_import">ಪ್ಲೇಪಟ್ಟಿ ಆಮದು ಮಾಡಿ</string>
<string name="favorite_list_import_copy">ಪ್ರತಿಯಾಗಿ ಆಮದು ಮಾಡಿ</string>
<string name="favorite_list_import_exists_message">\"%1$s\" ಪ್ಲೇಪಟ್ಟಿ ಈಗಾಗಲೇ ಅಸ್ತಿತ್ವದಲ್ಲಿದೆ. ಅದನ್ನು ಬದಲಾಯಿಸಲು ಅಥವಾ ಹೊಸ ಪ್ರತಿಯಾಗಿ ಆಮದು ಮಾಡಲು ಬಯಸುವಿರಾ?</string>
<string name="favorite_list_import_exists_title">ಪ್ಲೇಪಟ್ಟಿ ಈಗಾಗಲೇ ಅಸ್ತಿತ್ವದಲ್ಲಿದೆ</string>
<string name="favorite_list_import_target_message">%1$d ನಿಲ್ದಾಣಗಳು ಕಂಡುಬಂದಿವೆ. ಎಲ್ಲಾ ಮೆಚ್ಚಿನವುಗಳಿಗೆ ಅಥವಾ ಹೊಸ ಪ್ಲೇಪಟ್ಟಿಯಾಗಿ ಆಮದು ಮಾಡಬೇಕೇ?</string>
<string name="favorite_list_imported_default_name">ಆಮದು ಮಾಡಿದ ಪ್ಲೇಪಟ್ಟಿ</string>
<string name="notify_playlist_imported">\"%1$s\" ಆಮದು ಮಾಡಲಾಗಿದೆ (%2$d ನಿಲ್ದಾಣಗಳು)</string>

[values-ko]
<string name="accessibility_playlist_export">%1$s 내보내기</string>
<string name="action_replace">바꾸기</string>
<string name="favorite_list_export">재생목록 내보내기</string>
<string name="favorite_list_import">재생목록 가져오기</string>
<string name="favorite_list_import_copy">사본으로 가져오기</string>
<string name="favorite_list_import_exists_message">\"%1$s\" 재생목록이 이미 있습니다. 바꾸시겠습니까, 아니면 새 사본으로 가져오시겠습니까?</string>
<string name="favorite_list_import_exists_title">재생목록이 이미 있습니다</string>
<string name="favorite_list_import_target_message">%1$d개 방송국을 찾았습니다. 모든 즐겨찾기에 가져올까요, 아니면 새 재생목록으로 가져올까요?</string>
<string name="favorite_list_imported_default_name">가져온 재생목록</string>
<string name="notify_playlist_imported">\"%1$s\" 가져옴 (방송국 %2$d개)</string>

[values-ky]
<string name="accessibility_playlist_export">%1$s экспорттоо</string>
<string name="action_replace">Алмаштыруу</string>
<string name="favorite_list_export">Ойнотмо тизмени экспорттоо</string>
<string name="favorite_list_import">Ойнотмо тизмени импорттоо</string>
<string name="favorite_list_import_copy">Көчүрмө катары импорттоо</string>
<string name="favorite_list_import_exists_message">\"%1$s\" ойнотмо тизмеси мурунтан эле бар. Аны алмаштыргыңыз келеби же жаңы көчүрмө катары импорттогуңуз келеби?</string>
<string name="favorite_list_import_exists_title">Ойнотмо тизме мурунтан эле бар</string>
<string name="favorite_list_import_target_message">%1$d станция табылды. Бардык сүйүктүүлөргө же жаңы ойнотмо тизме катары импорттолсунбу?</string>
<string name="favorite_list_imported_default_name">Импорттолгон ойнотмо тизме</string>
<string name="notify_playlist_imported">\"%1$s\" импорттолду (%2$d станция)</string>

[values-lo]
<string name="accessibility_playlist_export">ສົ່ງອອກ %1$s</string>
<string name="action_replace">ແທນທີ່</string>
<string name="favorite_list_export">ສົ່ງອອກລາຍການຫຼິ້ນ</string>
<string name="favorite_list_import">ນຳເຂົ້າລາຍການຫຼິ້ນ</string>
<string name="favorite_list_import_copy">ນຳເຂົ້າເປັນສຳເນົາ</string>
<string name="favorite_list_import_exists_message">ມີລາຍການຫຼິ້ນ \"%1$s\" ຢູ່ແລ້ວ. ທ່ານຕ້ອງການແທນທີ່ ຫຼື ນຳເຂົ້າເປັນສຳເນົາໃໝ່ບໍ?</string>
<string name="favorite_list_import_exists_title">ມີລາຍການຫຼິ້ນຢູ່ແລ້ວ</string>
<string name="favorite_list_import_target_message">ພົບ %1$d ສະຖານີ. ນຳເຂົ້າໃສ່ລາຍການທີ່ມັກທັງໝົດ ຫຼື ເປັນລາຍການຫຼິ້ນໃໝ່?</string>
<string name="favorite_list_imported_default_name">ລາຍການຫຼິ້ນທີ່ນຳເຂົ້າ</string>
<string name="notify_playlist_imported">ນຳເຂົ້າ \"%1$s\" ແລ້ວ (%2$d ສະຖານີ)</string>

[values-lt]
<string name="accessibility_playlist_export">Eksportuoti %1$s</string>
<string name="action_replace">Pakeisti</string>
<string name="favorite_list_export">Eksportuoti grojaraštį</string>
<string name="favorite_list_import">Importuoti grojaraštį</string>
<string name="favorite_list_import_copy">Importuoti kaip kopiją</string>
<string name="favorite_list_import_exists_message">Grojaraštis \"%1$s\" jau yra. Ar norite jį pakeisti, ar importuoti kaip naują kopiją?</string>
<string name="favorite_list_import_exists_title">Grojaraštis jau yra</string>
<string name="favorite_list_import_target_message">Rasta stočių: %1$d. Importuoti į Visus mėgstamiausius ar kaip naują grojaraštį?</string>
<string name="favorite_list_imported_default_name">Importuotas grojaraštis</string>
<string name="notify_playlist_imported">Importuota \"%1$s\" (stočių: %2$d)</string>

[values-lv]
<string name="accessibility_playlist_export">Eksportēt %1$s</string>
<string name="action_replace">Aizstāt</string>
<string name="favorite_list_export">Eksportēt atskaņošanas sarakstu</string>
<string name="favorite_list_import">Importēt atskaņošanas sarakstu</string>
<string name="favorite_list_import_copy">Importēt kā kopiju</string>
<string name="favorite_list_import_exists_message">Atskaņošanas saraksts \"%1$s\" jau pastāv. Vai vēlaties to aizstāt vai importēt kā jaunu kopiju?</string>
<string name="favorite_list_import_exists_title">Atskaņošanas saraksts jau pastāv</string>
<string name="favorite_list_import_target_message">Atrastas %1$d stacijas. Importēt sadaļā Visa izlase vai kā jaunu atskaņošanas sarakstu?</string>
<string name="favorite_list_imported_default_name">Importēts atskaņošanas saraksts</string>
<string name="notify_playlist_imported">Importēts \"%1$s\" (%2$d stacijas)</string>

[values-mk]
<string name="accessibility_playlist_export">Извези %1$s</string>
<string name="action_replace">Замени</string>
<string name="favorite_list_export">Извези плејлиста</string>
<string name="favorite_list_import">Увези плејлиста</string>
<string name="favorite_list_import_copy">Увези како копија</string>
<string name="favorite_list_import_exists_message">Плејлистата \"%1$s\" веќе постои. Дали сакате да ја замените или да ја увезете како нова копија?</string>
<string name="favorite_list_import_exists_title">Плејлистата веќе постои</string>
<string name="favorite_list_import_target_message">Пронајдени се %1$d станици. Увези во Сите омилени или како нова плејлиста?</string>
<string name="favorite_list_imported_default_name">Увезена плејлиста</string>
<string name="notify_playlist_imported">Увезено \"%1$s\" (%2$d станици)</string>

[values-ml]
<string name="accessibility_playlist_export">%1$s കയറ്റുമതി ചെയ്യുക</string>
<string name="action_replace">മാറ്റിസ്ഥാപിക്കുക</string>
<string name="favorite_list_export">പ്ലേലിസ്റ്റ് കയറ്റുമതി ചെയ്യുക</string>
<string name="favorite_list_import">പ്ലേലിസ്റ്റ് ഇറക്കുമതി ചെയ്യുക</string>
<string name="favorite_list_import_copy">പകർപ്പായി ഇറക്കുമതി ചെയ്യുക</string>
<string name="favorite_list_import_exists_message">\"%1$s\" പ്ലേലിസ്റ്റ് നിലവിലുണ്ട്. ഇത് മാറ്റിസ്ഥാപിക്കണോ അതോ പുതിയ പകർപ്പായി ഇറക്കുമതി ചെയ്യണോ?</string>
<string name="favorite_list_import_exists_title">പ്ലേലിസ്റ്റ് നിലവിലുണ്ട്</string>
<string name="favorite_list_import_target_message">%1$d സ്റ്റേഷനുകൾ കണ്ടെത്തി. എല്ലാ പ്രിയങ്കരങ്ങളിലേക്കും അല്ലെങ്കിൽ പുതിയ പ്ലേലിസ്റ്റായി ഇറക്കുമതി ചെയ്യണോ?</string>
<string name="favorite_list_imported_default_name">ഇറക്കുമതി ചെയ്ത പ്ലേലിസ്റ്റ്</string>
<string name="notify_playlist_imported">\"%1$s\" ഇറക്കുമതി ചെയ്തു (%2$d സ്റ്റേഷനുകൾ)</string>

[values-mn]
<string name="accessibility_playlist_export">%1$s экспортлох</string>
<string name="action_replace">Солих</string>
<string name="favorite_list_export">Тоглуулах жагсаалт экспортлох</string>
<string name="favorite_list_import">Тоглуулах жагсаалт импортлох</string>
<string name="favorite_list_import_copy">Хуулбар болгон импортлох</string>
<string name="favorite_list_import_exists_message">\"%1$s\" тоглуулах жагсаалт аль хэдийн байна. Үүнийг солих уу эсвэл шинэ хуулбар болгон импортлох уу?</string>
<string name="favorite_list_import_exists_title">Тоглуулах жагсаалт аль хэдийн байна</string>
<string name="favorite_list_import_target_message">%1$d станц олдлоо. Бүх дуртайд эсвэл шинэ тоглуулах жагсаалт болгон импортлох уу?</string>
<string name="favorite_list_imported_default_name">Импортолсон тоглуулах жагсаалт</string>
<string name="notify_playlist_imported">\"%1$s\" импортоллоо (%2$d станц)</string>

[values-mr]
<string name="accessibility_playlist_export">%1$s निर्यात करा</string>
<string name="action_replace">बदला</string>
<string name="favorite_list_export">प्लेलिस्ट निर्यात करा</string>
<string name="favorite_list_import">प्लेलिस्ट आयात करा</string>
<string name="favorite_list_import_copy">प्रत म्हणून आयात करा</string>
<string name="favorite_list_import_exists_message">\"%1$s\" प्लेलिस्ट आधीपासून अस्तित्वात आहे. तुम्हाला ती बदलायची आहे की नवीन प्रत म्हणून आयात करायची आहे?</string>
<string name="favorite_list_import_exists_title">प्लेलिस्ट आधीपासून अस्तित्वात आहे</string>
<string name="favorite_list_import_target_message">%1$d स्टेशन्स सापडली. सर्व आवडत्यांमध्ये किंवा नवीन प्लेलिस्ट म्हणून आयात करायचे?</string>
<string name="favorite_list_imported_default_name">आयात केलेली प्लेलिस्ट</string>
<string name="notify_playlist_imported">\"%1$s\" आयात केले (%2$d स्टेशन्स)</string>

[values-ms]
<string name="accessibility_playlist_export">Eksport %1$s</string>
<string name="action_replace">Ganti</string>
<string name="favorite_list_export">Eksport senarai main</string>
<string name="favorite_list_import">Import senarai main</string>
<string name="favorite_list_import_copy">Import sebagai salinan</string>
<string name="favorite_list_import_exists_message">Senarai main \"%1$s\" sudah wujud. Adakah anda mahu menggantikannya atau mengimportnya sebagai salinan baharu?</string>
<string name="favorite_list_import_exists_title">Senarai main sudah wujud</string>
<string name="favorite_list_import_target_message">%1$d stesen ditemui. Import ke Semua kegemaran atau sebagai senarai main baharu?</string>
<string name="favorite_list_imported_default_name">Senarai main diimport</string>
<string name="notify_playlist_imported">\"%1$s\" diimport (%2$d stesen)</string>

[values-mt]
<string name="accessibility_playlist_export">Esporta %1$s</string>
<string name="action_replace">Ibdel</string>
<string name="favorite_list_export">Esporta playlist</string>
<string name="favorite_list_import">Importa playlist</string>
<string name="favorite_list_import_copy">Importa bħala kopja</string>
<string name="favorite_list_import_exists_message">Il-playlist \"%1$s\" diġà teżisti. Trid tissostitwiha jew timportaha bħala kopja ġdida?</string>
<string name="favorite_list_import_exists_title">Playlist diġà teżisti</string>
<string name="favorite_list_import_target_message">Nstabu %1$d stazzjonijiet. Importa fil-Favourites kollha jew bħala playlist ġdida?</string>
<string name="favorite_list_imported_default_name">Playlist importata</string>
<string name="notify_playlist_imported">\"%1$s\" importata (%2$d stazzjonijiet)</string>

[values-my]
<string name="accessibility_playlist_export">%1$s ကို ထုတ်ယူရန်</string>
<string name="action_replace">အစားထိုးရန်</string>
<string name="favorite_list_export">ဖွင့်စာရင်း ထုတ်ယူရန်</string>
<string name="favorite_list_import">ဖွင့်စာရင်း ထည့်သွင်းရန်</string>
<string name="favorite_list_import_copy">မိတ္တူအဖြစ် ထည့်သွင်းရန်</string>
<string name="favorite_list_import_exists_message">ဖွင့်စာရင်း \"%1$s\" ရှိနှင့်ပြီးဖြစ်သည်။ ၎င်းကို အစားထိုးလိုပါသလား သို့မဟုတ် မိတ္တူအသစ်အဖြစ် ထည့်သွင်းလိုပါသလား။</string>
<string name="favorite_list_import_exists_title">ဖွင့်စာရင်း ရှိနှင့်ပြီးဖြစ်သည်</string>
<string name="favorite_list_import_target_message">ဌာန %1$d ခု တွေ့ရှိသည်။ အကြိုက်ဆုံးအားလုံးထဲသို့ သို့မဟုတ် ဖွင့်စာရင်းအသစ်အဖြစ် ထည့်သွင်းမလား။</string>
<string name="favorite_list_imported_default_name">ထည့်သွင်းထားသော ဖွင့်စာရင်း</string>
<string name="notify_playlist_imported">\"%1$s\" ကို ထည့်သွင်းပြီးပါပြီ (ဌာန %2$d ခု)</string>

[values-nb]
<string name="accessibility_playlist_export">Eksporter %1$s</string>
<string name="action_replace">Erstatt</string>
<string name="favorite_list_export">Eksporter spilleliste</string>
<string name="favorite_list_import">Importer spilleliste</string>
<string name="favorite_list_import_copy">Importer som kopi</string>
<string name="favorite_list_import_exists_message">Spillelisten \"%1$s\" finnes allerede. Vil du erstatte den eller importere den som en ny kopi?</string>
<string name="favorite_list_import_exists_title">Spillelisten finnes allerede</string>
<string name="favorite_list_import_target_message">Fant %1$d stasjoner. Importer til Alle favoritter eller som en ny spilleliste?</string>
<string name="favorite_list_imported_default_name">Importert spilleliste</string>
<string name="notify_playlist_imported">Importerte \"%1$s\" (%2$d stasjoner)</string>

[values-ne]
<string name="accessibility_playlist_export">%1$s निर्यात गर्नुहोस्</string>
<string name="action_replace">बदल्नुहोस्</string>
<string name="favorite_list_export">प्लेलिस्ट निर्यात गर्नुहोस्</string>
<string name="favorite_list_import">प्लेलिस्ट आयात गर्नुहोस्</string>
<string name="favorite_list_import_copy">प्रतिलिपिका रूपमा आयात गर्नुहोस्</string>
<string name="favorite_list_import_exists_message">प्लेलिस्ट \"%1$s\" पहिले नै अवस्थित छ। के तपाईं यसलाई बदल्न वा नयाँ प्रतिलिपिका रूपमा आयात गर्न चाहनुहुन्छ?</string>
<string name="favorite_list_import_exists_title">प्लेलिस्ट पहिले नै अवस्थित छ</string>
<string name="favorite_list_import_target_message">%1$d स्टेसन फेला परे। सबै मनपर्नेमा वा नयाँ प्लेलिस्टका रूपमा आयात गर्ने?</string>
<string name="favorite_list_imported_default_name">आयातित प्लेलिस्ट</string>
<string name="notify_playlist_imported">\"%1$s\" आयात गरियो (%2$d स्टेसन)</string>

[values-nl]
<string name="accessibility_playlist_export">%1$s exporteren</string>
<string name="action_replace">Vervangen</string>
<string name="favorite_list_export">Afspeellijst exporteren</string>
<string name="favorite_list_import">Afspeellijst importeren</string>
<string name="favorite_list_import_copy">Importeren als kopie</string>
<string name="favorite_list_import_exists_message">De afspeellijst \"%1$s\" bestaat al. Wilt u deze vervangen of als nieuwe kopie importeren?</string>
<string name="favorite_list_import_exists_title">Afspeellijst bestaat al</string>
<string name="favorite_list_import_target_message">%1$d zenders gevonden. Importeren in Alle favorieten of als nieuwe afspeellijst?</string>
<string name="favorite_list_imported_default_name">Geïmporteerde afspeellijst</string>
<string name="notify_playlist_imported">\"%1$s\" geïmporteerd (%2$d zenders)</string>

[values-nn]
<string name="accessibility_playlist_export">Eksporter %1$s</string>
<string name="action_replace">Byt ut</string>
<string name="favorite_list_export">Eksporter speleliste</string>
<string name="favorite_list_import">Importer speleliste</string>
<string name="favorite_list_import_copy">Importer som kopi</string>
<string name="favorite_list_import_exists_message">Spelelista \"%1$s\" finst allereie. Vil du byta ho ut eller importera ho som ein ny kopi?</string>
<string name="favorite_list_import_exists_title">Spelelista finst allereie</string>
<string name="favorite_list_import_target_message">Fann %1$d stasjonar. Importera til Alle favorittar eller som ei ny speleliste?</string>
<string name="favorite_list_imported_default_name">Importert speleliste</string>
<string name="notify_playlist_imported">Importerte \"%1$s\" (%2$d stasjonar)</string>

[values-or]
<string name="accessibility_playlist_export">%1$s ରପ୍ତାନି କରନ୍ତୁ</string>
<string name="action_replace">ବଦଳାନ୍ତୁ</string>
<string name="favorite_list_export">ପ୍ଲେଲିଷ୍ଟ ରପ୍ତାନି କରନ୍ତୁ</string>
<string name="favorite_list_import">ପ୍ଲେଲିଷ୍ଟ ଆମଦାନୀ କରନ୍ତୁ</string>
<string name="favorite_list_import_copy">କପି ଭାବେ ଆମଦାନୀ କରନ୍ତୁ</string>
<string name="favorite_list_import_exists_message">ପ୍ଲେଲିଷ୍ଟ \"%1$s\" ପୂର୍ବରୁ ଅଛି। ଆପଣ ଏହାକୁ ବଦଳାଇବାକୁ କିମ୍ବା ନୂଆ କପି ଭାବେ ଆମଦାନୀ କରିବାକୁ ଚାହୁଁଛନ୍ତି କି?</string>
<string name="favorite_list_import_exists_title">ପ୍ଲେଲିଷ୍ଟ ପୂର୍ବରୁ ଅଛି</string>
<string name="favorite_list_import_target_message">%1$d ଷ୍ଟେସନ୍ ମିଳିଲା। ସମସ୍ତ ପସନ୍ଦରେ କିମ୍ବା ନୂଆ ପ୍ଲେଲିଷ୍ଟ ଭାବେ ଆମଦାନୀ କରିବେ?</string>
<string name="favorite_list_imported_default_name">ଆମଦାନୀ ହୋଇଥିବା ପ୍ଲେଲିଷ୍ଟ</string>
<string name="notify_playlist_imported">\"%1$s\" ଆମଦାନୀ ହେଲା (%2$d ଷ୍ଟେସନ୍)</string>

[values-pa]
<string name="accessibility_playlist_export">%1$s ਨਿਰਯਾਤ ਕਰੋ</string>
<string name="action_replace">ਬਦਲੋ</string>
<string name="favorite_list_export">ਪਲੇਲਿਸਟ ਨਿਰਯਾਤ ਕਰੋ</string>
<string name="favorite_list_import">ਪਲੇਲਿਸਟ ਆਯਾਤ ਕਰੋ</string>
<string name="favorite_list_import_copy">ਕਾਪੀ ਵਜੋਂ ਆਯਾਤ ਕਰੋ</string>
<string name="favorite_list_import_exists_message">ਪਲੇਲਿਸਟ \"%1$s\" ਪਹਿਲਾਂ ਹੀ ਮੌਜੂਦ ਹੈ। ਕੀ ਤੁਸੀਂ ਇਸਨੂੰ ਬਦਲਣਾ ਚਾਹੁੰਦੇ ਹੋ ਜਾਂ ਨਵੀਂ ਕਾਪੀ ਵਜੋਂ ਆਯਾਤ ਕਰਨਾ ਚਾਹੁੰਦੇ ਹੋ?</string>
<string name="favorite_list_import_exists_title">ਪਲੇਲਿਸਟ ਪਹਿਲਾਂ ਹੀ ਮੌਜੂਦ ਹੈ</string>
<string name="favorite_list_import_target_message">%1$d ਸਟੇਸ਼ਨ ਮਿਲੇ। ਸਾਰੇ ਮਨਪਸੰਦ ਵਿੱਚ ਜਾਂ ਨਵੀਂ ਪਲੇਲਿਸਟ ਵਜੋਂ ਆਯਾਤ ਕਰਨਾ ਹੈ?</string>
<string name="favorite_list_imported_default_name">ਆਯਾਤ ਕੀਤੀ ਪਲੇਲਿਸਟ</string>
<string name="notify_playlist_imported">\"%1$s\" ਆਯਾਤ ਕੀਤੀ ਗਈ (%2$d ਸਟੇਸ਼ਨ)</string>

[values-pl]
<string name="accessibility_playlist_export">Eksportuj %1$s</string>
<string name="action_replace">Zastąp</string>
<string name="favorite_list_export">Eksportuj playlistę</string>
<string name="favorite_list_import">Importuj playlistę</string>
<string name="favorite_list_import_copy">Importuj jako kopię</string>
<string name="favorite_list_import_exists_message">Playlista „%1$s” już istnieje. Czy chcesz ją zastąpić, czy zaimportować jako nową kopię?</string>
<string name="favorite_list_import_exists_title">Playlista już istnieje</string>
<string name="favorite_list_import_target_message">Znaleziono stacji: %1$d. Zaimportować do Wszystkich ulubionych czy jako nową playlistę?</string>
<string name="favorite_list_imported_default_name">Zaimportowana playlista</string>
<string name="notify_playlist_imported">Zaimportowano „%1$s” (stacji: %2$d)</string>

[values-ps]
<string name="accessibility_playlist_export">%1$s صادر کړئ</string>
<string name="action_replace">ځای په ځای کړئ</string>
<string name="favorite_list_export">پلې لېست صادر کړئ</string>
<string name="favorite_list_import">پلې لېست وارد کړئ</string>
<string name="favorite_list_import_copy">د کاپي په توګه وارد کړئ</string>
<string name="favorite_list_import_exists_message">پلې لېست \"%1$s\" له مخکې شته دی. ایا غواړئ بدل یې کړئ یا د نوي کاپي په توګه وارد یې کړئ؟</string>
<string name="favorite_list_import_exists_title">پلې لېست له مخکې شته دی</string>
<string name="favorite_list_import_target_message">%1$d سټېشنونه وموندل شول. په ټولو خوښو کې یا د نوي پلې لېست په توګه وارد شي؟</string>
<string name="favorite_list_imported_default_name">وارد شوی پلې لېست</string>
<string name="notify_playlist_imported">\"%1$s\" وارد شو (%2$d سټېشنونه)</string>

[values-pt]
<string name="accessibility_playlist_export">Exportar %1$s</string>
<string name="action_replace">Substituir</string>
<string name="favorite_list_export">Exportar playlist</string>
<string name="favorite_list_import">Importar playlist</string>
<string name="favorite_list_import_copy">Importar como cópia</string>
<string name="favorite_list_import_exists_message">A playlist \"%1$s\" já existe. Pretende substituí-la ou importá-la como uma nova cópia?</string>
<string name="favorite_list_import_exists_title">A playlist já existe</string>
<string name="favorite_list_import_target_message">Foram encontradas %1$d estações. Importar para Todos os favoritos ou como uma nova playlist?</string>
<string name="favorite_list_imported_default_name">Playlist importada</string>
<string name="notify_playlist_imported">\"%1$s\" importada (%2$d estações)</string>

[values-pt-rBR]
<string name="accessibility_playlist_export">Exportar %1$s</string>
<string name="action_replace">Substituir</string>
<string name="favorite_list_export">Exportar playlist</string>
<string name="favorite_list_import">Importar playlist</string>
<string name="favorite_list_import_copy">Importar como cópia</string>
<string name="favorite_list_import_exists_message">A playlist \"%1$s\" já existe. Deseja substituí-la ou importá-la como uma nova cópia?</string>
<string name="favorite_list_import_exists_title">A playlist já existe</string>
<string name="favorite_list_import_target_message">%1$d estações encontradas. Importar para Todos os favoritos ou como uma nova playlist?</string>
<string name="favorite_list_imported_default_name">Playlist importada</string>
<string name="notify_playlist_imported">\"%1$s\" importada (%2$d estações)</string>

[values-rm]
<string name="accessibility_playlist_export">Exportar %1$s</string>
<string name="action_replace">Substituir</string>
<string name="favorite_list_export">Exportar la playlist</string>
<string name="favorite_list_import">Importar la playlist</string>
<string name="favorite_list_import_copy">Importar sco copia</string>
<string name="favorite_list_import_exists_message">La playlist «%1$s» exista gia. Vulais Vus substituir ella u importar sco copia nova?</string>
<string name="favorite_list_import_exists_title">La playlist exista gia</string>
<string name="favorite_list_import_target_message">Chattà %1$d emetturs. Importar en Tut ils favurits u sco nova playlist?</string>
<string name="favorite_list_imported_default_name">Playlist importada</string>
<string name="notify_playlist_imported">«%1$s» importada (%2$d emetturs)</string>

[values-ro]
<string name="accessibility_playlist_export">Exportă %1$s</string>
<string name="action_replace">Înlocuiește</string>
<string name="favorite_list_export">Exportă playlistul</string>
<string name="favorite_list_import">Importă playlistul</string>
<string name="favorite_list_import_copy">Importă ca o copie</string>
<string name="favorite_list_import_exists_message">Playlistul \"%1$s\" există deja. Vrei să îl înlocuiești sau să îl imporți ca pe o copie nouă?</string>
<string name="favorite_list_import_exists_title">Playlistul există deja</string>
<string name="favorite_list_import_target_message">S-au găsit %1$d posturi. Importi în Toate favoritele sau ca un playlist nou?</string>
<string name="favorite_list_imported_default_name">Playlist importat</string>
<string name="notify_playlist_imported">S-a importat \"%1$s\" (%2$d posturi)</string>

[values-ru]
<string name="accessibility_playlist_export">Экспортировать %1$s</string>
<string name="action_replace">Заменить</string>
<string name="favorite_list_export">Экспортировать плейлист</string>
<string name="favorite_list_import">Импортировать плейлист</string>
<string name="favorite_list_import_copy">Импортировать как копию</string>
<string name="favorite_list_import_exists_message">Плейлист «%1$s» уже существует. Заменить его или импортировать как новую копию?</string>
<string name="favorite_list_import_exists_title">Плейлист уже существует</string>
<string name="favorite_list_import_target_message">Найдено станций: %1$d. Импортировать во Все избранное или как новый плейлист?</string>
<string name="favorite_list_imported_default_name">Импортированный плейлист</string>
<string name="notify_playlist_imported">Импортирован «%1$s» (станций: %2$d)</string>

[values-si]
<string name="accessibility_playlist_export">%1$s අපනයනය කරන්න</string>
<string name="action_replace">ප්‍රතිස්ථාපනය කරන්න</string>
<string name="favorite_list_export">ධාවන ලැයිස්තුව අපනයනය කරන්න</string>
<string name="favorite_list_import">ධාවන ලැයිස්තුව ආයාත කරන්න</string>
<string name="favorite_list_import_copy">පිටපතක් ලෙස ආයාත කරන්න</string>
<string name="favorite_list_import_exists_message">\"%1$s\" ධාවන ලැයිස්තුව දැනටමත් පවතී. එය ප්‍රතිස්ථාපනය කිරීමට හෝ නව පිටපතක් ලෙස ආයාත කිරීමට අවශ්‍යද?</string>
<string name="favorite_list_import_exists_title">ධාවන ලැයිස්තුව දැනටමත් පවතී</string>
<string name="favorite_list_import_target_message">නාලිකා %1$d ක් හමු විය. සියලුම ප්‍රියතමයන් වෙත හෝ නව ධාවන ලැයිස්තුවක් ලෙස ආයාත කරන්නද?</string>
<string name="favorite_list_imported_default_name">ආයාත කළ ධාවන ලැයිස්තුව</string>
<string name="notify_playlist_imported">\"%1$s\" ආයාත කෙරිණි (නාලිකා %2$d)</string>

[values-sk]
<string name="accessibility_playlist_export">Exportovať %1$s</string>
<string name="action_replace">Nahradiť</string>
<string name="favorite_list_export">Exportovať zoznam skladieb</string>
<string name="favorite_list_import">Importovať zoznam skladieb</string>
<string name="favorite_list_import_copy">Importovať ako kópiu</string>
<string name="favorite_list_import_exists_message">Zoznam skladieb \"%1$s\" už existuje. Chcete ho nahradiť alebo importovať ako novú kópiu?</string>
<string name="favorite_list_import_exists_title">Zoznam skladieb už existuje</string>
<string name="favorite_list_import_target_message">Nájdených staníc: %1$d. Importovať do Všetkých obľúbených alebo ako nový zoznam skladieb?</string>
<string name="favorite_list_imported_default_name">Importovaný zoznam skladieb</string>
<string name="notify_playlist_imported">Importované \"%1$s\" (staníc: %2$d)</string>

[values-sl]
<string name="accessibility_playlist_export">Izvozi %1$s</string>
<string name="action_replace">Zamenjaj</string>
<string name="favorite_list_export">Izvozi seznam predvajanja</string>
<string name="favorite_list_import">Uvozi seznam predvajanja</string>
<string name="favorite_list_import_copy">Uvozi kot kopijo</string>
<string name="favorite_list_import_exists_message">Seznam predvajanja \"%1$s\" že obstaja. Ga želite zamenjati ali uvoziti kot novo kopijo?</string>
<string name="favorite_list_import_exists_title">Seznam predvajanja že obstaja</string>
<string name="favorite_list_import_target_message">Najdenih postaj: %1$d. Uvoziti v Vse priljubljene ali kot nov seznam predvajanja?</string>
<string name="favorite_list_imported_default_name">Uvožen seznam predvajanja</string>
<string name="notify_playlist_imported">Uvoženo \"%1$s\" (postaj: %2$d)</string>

[values-sq]
<string name="accessibility_playlist_export">Eksporto %1$s</string>
<string name="action_replace">Zëvendëso</string>
<string name="favorite_list_export">Eksporto listën e luajtjes</string>
<string name="favorite_list_import">Importo listën e luajtjes</string>
<string name="favorite_list_import_copy">Importo si kopje</string>
<string name="favorite_list_import_exists_message">Lista e luajtjes \"%1$s\" ekziston tashmë. Dëshiron ta zëvendësosh apo ta importosh si kopje të re?</string>
<string name="favorite_list_import_exists_title">Lista e luajtjes ekziston tashmë</string>
<string name="favorite_list_import_target_message">U gjetën %1$d stacione. Të importohen te Të gjitha të preferuarat apo si listë e re luajtjeje?</string>
<string name="favorite_list_imported_default_name">Listë e importuar luajtjeje</string>
<string name="notify_playlist_imported">U importua \"%1$s\" (%2$d stacione)</string>

[values-sr]
<string name="accessibility_playlist_export">Извези %1$s</string>
<string name="action_replace">Замени</string>
<string name="favorite_list_export">Извези плејлисту</string>
<string name="favorite_list_import">Увези плејлисту</string>
<string name="favorite_list_import_copy">Увези као копију</string>
<string name="favorite_list_import_exists_message">Плејлиста „%1$s“ већ постоји. Желите ли да је замените или увезете као нову копију?</string>
<string name="favorite_list_import_exists_title">Плејлиста већ постоји</string>
<string name="favorite_list_import_target_message">Пронађено станица: %1$d. Увести у Све омиљене или као нову плејлисту?</string>
<string name="favorite_list_imported_default_name">Увезена плејлиста</string>
<string name="notify_playlist_imported">Увезено „%1$s“ (станица: %2$d)</string>

[values-sv]
<string name="accessibility_playlist_export">Exportera %1$s</string>
<string name="action_replace">Ersätt</string>
<string name="favorite_list_export">Exportera spellista</string>
<string name="favorite_list_import">Importera spellista</string>
<string name="favorite_list_import_copy">Importera som kopia</string>
<string name="favorite_list_import_exists_message">Spellistan \"%1$s\" finns redan. Vill du ersätta den eller importera den som en ny kopia?</string>
<string name="favorite_list_import_exists_title">Spellistan finns redan</string>
<string name="favorite_list_import_target_message">Hittade %1$d stationer. Importera till Alla favoriter eller som en ny spellista?</string>
<string name="favorite_list_imported_default_name">Importerad spellista</string>
<string name="notify_playlist_imported">Importerade \"%1$s\" (%2$d stationer)</string>

[values-sw]
<string name="accessibility_playlist_export">Hamisha %1$s</string>
<string name="action_replace">Badilisha</string>
<string name="favorite_list_export">Hamisha orodha ya kucheza</string>
<string name="favorite_list_import">Ingiza orodha ya kucheza</string>
<string name="favorite_list_import_copy">Ingiza kama nakala</string>
<string name="favorite_list_import_exists_message">Orodha ya kucheza \"%1$s\" tayari ipo. Je, ungependa kuibadilisha au kuiingiza kama nakala mpya?</string>
<string name="favorite_list_import_exists_title">Orodha ya kucheza tayari ipo</string>
<string name="favorite_list_import_target_message">Vituo %1$d vimepatikana. Ingiza kwenye Vipendwa Vyote au kama orodha mpya ya kucheza?</string>
<string name="favorite_list_imported_default_name">Orodha ya kucheza iliyoingizwa</string>
<string name="notify_playlist_imported">\"%1$s\" imeingizwa (vituo %2$d)</string>

[values-ta]
<string name="accessibility_playlist_export">%1$s ஏற்றுமதி செய்</string>
<string name="action_replace">மாற்று</string>
<string name="favorite_list_export">பிளேலிஸ்ட்டை ஏற்றுமதி செய்</string>
<string name="favorite_list_import">பிளேலிஸ்ட்டை இறக்குமதி செய்</string>
<string name="favorite_list_import_copy">நகலாக இறக்குமதி செய்</string>
<string name="favorite_list_import_exists_message">\"%1$s\" பிளேலிஸ்ட் ஏற்கனவே உள்ளது. அதை மாற்ற வேண்டுமா அல்லது புதிய நகலாக இறக்குமதி செய்ய வேண்டுமா?</string>
<string name="favorite_list_import_exists_title">பிளேலிஸ்ட் ஏற்கனவே உள்ளது</string>
<string name="favorite_list_import_target_message">%1$d நிலையங்கள் கண்டறியப்பட்டன. அனைத்து பிடித்தவைகளிலும் அல்லது புதிய பிளேலிஸ்ட்டாக இறக்குமதி செய்யவா?</string>
<string name="favorite_list_imported_default_name">இறக்குமதி செய்யப்பட்ட பிளேலிஸ்ட்</string>
<string name="notify_playlist_imported">\"%1$s\" இறக்குமதி செய்யப்பட்டது (%2$d நிலையங்கள்)</string>

[values-te]
<string name="accessibility_playlist_export">%1$s ఎగుమతి చేయి</string>
<string name="action_replace">భర్తీ చేయి</string>
<string name="favorite_list_export">ప్లేజాబితాను ఎగుమతి చేయి</string>
<string name="favorite_list_import">ప్లేజాబితాను దిగుమతి చేయి</string>
<string name="favorite_list_import_copy">కాపీగా దిగుమతి చేయి</string>
<string name="favorite_list_import_exists_message">\"%1$s\" ప్లేజాబితా ఇప్పటికే ఉంది. దాన్ని భర్తీ చేయాలా లేదా కొత్త కాపీగా దిగుమతి చేయాలా?</string>
<string name="favorite_list_import_exists_title">ప్లేజాబితా ఇప్పటికే ఉంది</string>
<string name="favorite_list_import_target_message">%1$d స్టేషన్‌లు కనుగొనబడ్డాయి. అన్ని ఇష్టమైన వాటికి లేదా కొత్త ప్లేజాబితాగా దిగుమతి చేయాలా?</string>
<string name="favorite_list_imported_default_name">దిగుమతి చేసిన ప్లేజాబితా</string>
<string name="notify_playlist_imported">\"%1$s\" దిగుమతి చేయబడింది (%2$d స్టేషన్‌లు)</string>

[values-th]
<string name="accessibility_playlist_export">ส่งออก %1$s</string>
<string name="action_replace">แทนที่</string>
<string name="favorite_list_export">ส่งออกเพลย์ลิสต์</string>
<string name="favorite_list_import">นำเข้าเพลย์ลิสต์</string>
<string name="favorite_list_import_copy">นำเข้าเป็นสำเนา</string>
<string name="favorite_list_import_exists_message">มีเพลย์ลิสต์ \"%1$s\" อยู่แล้ว คุณต้องการแทนที่หรือนำเข้าเป็นสำเนาใหม่?</string>
<string name="favorite_list_import_exists_title">มีเพลย์ลิสต์อยู่แล้ว</string>
<string name="favorite_list_import_target_message">พบ %1$d สถานี นำเข้าสู่รายการโปรดทั้งหมดหรือเป็นเพลย์ลิสต์ใหม่?</string>
<string name="favorite_list_imported_default_name">เพลย์ลิสต์ที่นำเข้า</string>
<string name="notify_playlist_imported">นำเข้า \"%1$s\" แล้ว (%2$d สถานี)</string>

[values-tr]
<string name="accessibility_playlist_export">%1$s dışa aktar</string>
<string name="action_replace">Değiştir</string>
<string name="favorite_list_export">Oynatma listesini dışa aktar</string>
<string name="favorite_list_import">Oynatma listesini içe aktar</string>
<string name="favorite_list_import_copy">Kopya olarak içe aktar</string>
<string name="favorite_list_import_exists_message">\"%1$s\" oynatma listesi zaten var. Değiştirmek mi yoksa yeni bir kopya olarak içe aktarmak mı istiyorsunuz?</string>
<string name="favorite_list_import_exists_title">Oynatma listesi zaten var</string>
<string name="favorite_list_import_target_message">%1$d istasyon bulundu. Tüm favorilere mi yoksa yeni bir oynatma listesi olarak mı aktarılsın?</string>
<string name="favorite_list_imported_default_name">İçe aktarılan oynatma listesi</string>
<string name="notify_playlist_imported">\"%1$s\" içe aktarıldı (%2$d istasyon)</string>

[values-uk]
<string name="accessibility_playlist_export">Експортувати %1$s</string>
<string name="action_replace">Замінити</string>
<string name="favorite_list_export">Експортувати плейлист</string>
<string name="favorite_list_import">Імпортувати плейлист</string>
<string name="favorite_list_import_copy">Імпортувати як копію</string>
<string name="favorite_list_import_exists_message">Плейлист «%1$s» уже існує. Замінити його чи імпортувати як нову копію?</string>
<string name="favorite_list_import_exists_title">Плейлист уже існує</string>
<string name="favorite_list_import_target_message">Знайдено станцій: %1$d. Імпортувати у Всі вибрані чи як новий плейлист?</string>
<string name="favorite_list_imported_default_name">Імпортований плейлист</string>
<string name="notify_playlist_imported">Імпортовано «%1$s» (станцій: %2$d)</string>

[values-ur]
<string name="accessibility_playlist_export">%1$s برآمد کریں</string>
<string name="action_replace">تبدیل کریں</string>
<string name="favorite_list_export">پلے لسٹ برآمد کریں</string>
<string name="favorite_list_import">پلے لسٹ درآمد کریں</string>
<string name="favorite_list_import_copy">کاپی کے طور پر درآمد کریں</string>
<string name="favorite_list_import_exists_message">پلے لسٹ \"%1$s\" پہلے سے موجود ہے۔ کیا آپ اسے تبدیل کرنا چاہتے ہیں یا نئی کاپی کے طور پر درآمد کرنا چاہتے ہیں؟</string>
<string name="favorite_list_import_exists_title">پلے لسٹ پہلے سے موجود ہے</string>
<string name="favorite_list_import_target_message">%1$d اسٹیشن ملے۔ تمام پسندیدہ میں یا نئی پلے لسٹ کے طور پر درآمد کریں؟</string>
<string name="favorite_list_imported_default_name">درآمد شدہ پلے لسٹ</string>
<string name="notify_playlist_imported">\"%1$s\" درآمد ہو گئی (%2$d اسٹیشن)</string>

[values-uz]
<string name="accessibility_playlist_export">%1$s eksport qilish</string>
<string name="action_replace">Almashtirish</string>
<string name="favorite_list_export">Pleylistni eksport qilish</string>
<string name="favorite_list_import">Pleylistni import qilish</string>
<string name="favorite_list_import_copy">Nusxa sifatida import qilish</string>
<string name="favorite_list_import_exists_message">\"%1$s\" pleylist allaqachon mavjud. Uni almashtirmoqchimisiz yoki yangi nusxa sifatida import qilmoqchimisiz?</string>
<string name="favorite_list_import_exists_title">Pleylist allaqachon mavjud</string>
<string name="favorite_list_import_target_message">%1$d ta stansiya topildi. Barcha sevimlilarga yoki yangi pleylist sifatida import qilinsinmi?</string>
<string name="favorite_list_imported_default_name">Import qilingan pleylist</string>
<string name="notify_playlist_imported">\"%1$s\" import qilindi (%2$d ta stansiya)</string>

[values-vi]
<string name="accessibility_playlist_export">Xuất %1$s</string>
<string name="action_replace">Thay thế</string>
<string name="favorite_list_export">Xuất danh sách phát</string>
<string name="favorite_list_import">Nhập danh sách phát</string>
<string name="favorite_list_import_copy">Nhập dưới dạng bản sao</string>
<string name="favorite_list_import_exists_message">Danh sách phát \"%1$s\" đã tồn tại. Bạn muốn thay thế hay nhập dưới dạng bản sao mới?</string>
<string name="favorite_list_import_exists_title">Danh sách phát đã tồn tại</string>
<string name="favorite_list_import_target_message">Đã tìm thấy %1$d đài. Nhập vào Tất cả mục yêu thích hay dưới dạng danh sách phát mới?</string>
<string name="favorite_list_imported_default_name">Danh sách phát đã nhập</string>
<string name="notify_playlist_imported">Đã nhập \"%1$s\" (%2$d đài)</string>

[values-xh]
<string name="accessibility_playlist_export">Thumela ngaphandle i-%1$s</string>
<string name="action_replace">Faka endaweni</string>
<string name="favorite_list_export">Thumela ngaphandle uluhlu lokudlala</string>
<string name="favorite_list_import">Thatha ngaphandle uluhlu lokudlala</string>
<string name="favorite_list_import_copy">Thatha ngaphandle njengekopi</string>
<string name="favorite_list_import_exists_message">Uluhlu lokudlalayo \"%1$s\" sele lukhona. Ngaba uyafuna ukulufaka endaweni okanye uluthathe ngaphandle njengekopi entsha?</string>
<string name="favorite_list_import_exists_title">Uluhlu lokudlalayo sele lukhona</string>
<string name="favorite_list_import_target_message">Kufunyenwe izitishi ezi-%1$d. Thatha ngaphandle kuzo Zonke izintandokazi okanye njengoluhlu olutsha lokudlala?</string>
<string name="favorite_list_imported_default_name">Uluhlu lokudlalayo oluthathwe ngaphandle</string>
<string name="notify_playlist_imported">Kuthathwe ngaphandle \"%1$s\" (izitishi ezi-%2$d)</string>

[values-yi]
<string name="accessibility_playlist_export">עקספּאָרטירן %1$s</string>
<string name="action_replace">פֿאַרבײַטן</string>
<string name="favorite_list_export">עקספּאָרטירן פּלייליסט</string>
<string name="favorite_list_import">אימפּאָרטירן פּלייליסט</string>
<string name="favorite_list_import_copy">אימפּאָרטירן ווי אַ קאָפּיע</string>
<string name="favorite_list_import_exists_message">די פּלייליסט \"%1$s\" עקסיסטירט שוין. צי ווילט איר זי פֿאַרבײַטן אָדער אימפּאָרטירן ווי אַ נײַע קאָפּיע?</string>
<string name="favorite_list_import_exists_title">פּלייליסט עקסיסטירט שוין</string>
<string name="favorite_list_import_target_message">%1$d סטאַנציעס געפֿונען. אימפּאָרטירן אין אַלע פֿאַוואָריטן אָדער ווי אַ נײַע פּלייליסט?</string>
<string name="favorite_list_imported_default_name">אימפּאָרטירטע פּלייליסט</string>
<string name="notify_playlist_imported">\"%1$s\" אימפּאָרטירט (%2$d סטאַנציעס)</string>

[values-yo]
<string name="accessibility_playlist_export">Ṣe àgbéjáde %1$s</string>
<string name="action_replace">Rọ́pò</string>
<string name="favorite_list_export">Ṣe àgbéjáde àkójọ orin</string>
<string name="favorite_list_import">Gbé àkójọ orin wọlé</string>
<string name="favorite_list_import_copy">Gbé wọlé gẹ́gẹ́ bí ẹ̀dà</string>
<string name="favorite_list_import_exists_message">Àkójọ orin \"%1$s\" wà tẹ́lẹ̀. Ṣé o fẹ́ rọ́pò rẹ̀ tàbí gbé e wọlé gẹ́gẹ́ bí ẹ̀dà tuntun?</string>
<string name="favorite_list_import_exists_title">Àkójọ orin wà tẹ́lẹ̀</string>
<string name="favorite_list_import_target_message">A rí àwọn ibùdó %1$d. Gbé wọlé sínú Gbogbo àwọn àyànfẹ́ tàbí gẹ́gẹ́ bí àkójọ orin tuntun?</string>
<string name="favorite_list_imported_default_name">Àkójọ orin tí a gbé wọlé</string>
<string name="notify_playlist_imported">A gbé \"%1$s\" wọlé (àwọn ibùdó %2$d)</string>

[values-zh-rCN]
<string name="accessibility_playlist_export">导出 %1$s</string>
<string name="action_replace">替换</string>
<string name="favorite_list_export">导出播放列表</string>
<string name="favorite_list_import">导入播放列表</string>
<string name="favorite_list_import_copy">作为副本导入</string>
<string name="favorite_list_import_exists_message">播放列表“%1$s”已存在。要替换它还是作为新副本导入？</string>
<string name="favorite_list_import_exists_title">播放列表已存在</string>
<string name="favorite_list_import_target_message">找到 %1$d 个电台。导入到全部收藏还是作为新播放列表？</string>
<string name="favorite_list_imported_default_name">已导入的播放列表</string>
<string name="notify_playlist_imported">已导入“%1$s”（%2$d 个电台）</string>

[values-zh-rHK]
<string name="accessibility_playlist_export">匯出 %1$s</string>
<string name="action_replace">取代</string>
<string name="favorite_list_export">匯出播放清單</string>
<string name="favorite_list_import">匯入播放清單</string>
<string name="favorite_list_import_copy">作為複本匯入</string>
<string name="favorite_list_import_exists_message">播放清單「%1$s」已存在。要取代它還是作為新複本匯入？</string>
<string name="favorite_list_import_exists_title">播放清單已存在</string>
<string name="favorite_list_import_target_message">找到 %1$d 個電台。匯入至全部最愛還是作為新播放清單？</string>
<string name="favorite_list_imported_default_name">已匯入的播放清單</string>
<string name="notify_playlist_imported">已匯入「%1$s」（%2$d 個電台）</string>

[values-zh-rTW]
<string name="accessibility_playlist_export">匯出 %1$s</string>
<string name="action_replace">取代</string>
<string name="favorite_list_export">匯出播放清單</string>
<string name="favorite_list_import">匯入播放清單</string>
<string name="favorite_list_import_copy">作為複本匯入</string>
<string name="favorite_list_import_exists_message">播放清單「%1$s」已存在。要取代它還是作為新複本匯入？</string>
<string name="favorite_list_import_exists_title">播放清單已存在</string>
<string name="favorite_list_import_target_message">找到 %1$d 個電台。匯入至全部最愛還是作為新播放清單？</string>
<string name="favorite_list_imported_default_name">已匯入的播放清單</string>
<string name="notify_playlist_imported">已匯入「%1$s」（%2$d 個電台）</string>

[values-zu]
<string name="accessibility_playlist_export">Thumela i-%1$s</string>
<string name="action_replace">Faka esikhundleni</string>
<string name="favorite_list_export">Thumela uhlu lwadlalwayo</string>
<string name="favorite_list_import">Ngenisa uhlu lwadlalwayo</string>
<string name="favorite_list_import_copy">Ngenisa njengekhophi</string>
<string name="favorite_list_import_exists_message">Uhlu lwadlalwayo \"%1$s\" seluvele lukhona. Ingabe ufuna ukulufaka esikhundleni noma ukulungenisa njengekhophi entsha?</string>
<string name="favorite_list_import_exists_title">Uhlu lwadlalwayo seluvele lukhona</string>
<string name="favorite_list_import_target_message">Kutholakale iziteshi ezi-%1$d. Ngenisa Kuzo Zonke izintandokazi noma njengohlu lwadlalwayo olusha?</string>
<string name="favorite_list_imported_default_name">Uhlu lwadlalwayo olungenisiwe</string>
<string name="notify_playlist_imported">Kungeniswe \"%1$s\" (iziteshi ezi-%2$d)</string>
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