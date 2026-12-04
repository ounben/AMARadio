import os
import re

translations_data = """
[values-af]
<string name="action_shuffle_play">Speel ewekansige stasie</string>
<string name="radio_browser_unreachable">radio-browser.info is tans onbereikbaar</string>
<string name="settings_show_scroll_buttons">Rolnavigasieknoppies</string>
<string name="settings_show_scroll_buttons_desc">Wys knoppies om vinnig na bo en onder te rol in die onderste regter navigasiebalk</string>
<string name="settings_show_shuffle_button">Skommelknoppie</string>
<string name="settings_show_shuffle_button_desc">Wys knoppie om \'n ewekansige stasie te speel in die onderste regter navigasiebalk</string>

[values-am]
<string name="action_shuffle_play">የዘፈቀደ ጣቢያ አጫውት</string>
<string name="radio_browser_unreachable">radio-browser.info በአሁኑ ጊዜ ተደራሽ አይደለም</string>
<string name="settings_show_scroll_buttons">የማሸብለያ አሰሳ አዝራሮች</string>
<string name="settings_show_scroll_buttons_desc">በታችኛው ቀኝ የአሰሳ አሞሌ ላይ ወደ ላይ እና ወደ ታች በፍጥነት የማሸብለያ አዝራሮችን አሳይ</string>
<string name="settings_show_shuffle_button">የማshuffle አዝራር</string>
<string name="settings_show_shuffle_button_desc">በታችኛው ቀኝ የአሰሳ አሞሌ ላይ የዘፈቀደ ጣቢያ ማጫወቻ አዝራር አሳይ</string>

[values-ar]
<string name="action_shuffle_play">تشغيل محطة عشوائية</string>
<string name="radio_browser_unreachable">radio-browser.info غير متاح حاليًا</string>
<string name="settings_show_scroll_buttons">أزرار التنقل للتمرير</string>
<string name="settings_show_scroll_buttons_desc">إظهار أزرار التمرير السريع للأعلى وللأسفل في شريط التنقل السفلي الأيمن</string>
<string name="settings_show_shuffle_button">زر التشغيل العشوائي</string>
<string name="settings_show_shuffle_button_desc">إظهار زر تشغيل محطة عشوائية في شريط التنقل السفلي الأيمن</string>

[values-as]
<string name="action_shuffle_play">ৰেণ্ডম ষ্টেচন চলাওক</string>
<string name="radio_browser_unreachable">radio-browser.info বৰ্তমানে উপলব্ধ নহয়</string>
<string name="settings_show_scroll_buttons">স্ক্ৰল নেভিগেচন বুটাম</string>
<string name="settings_show_scroll_buttons_desc">তলৰ সোঁফালৰ নেভিগেচন বাৰত ওপৰলৈ আৰু তললৈ দ্ৰুত স্ক্ৰল কৰাৰ বুটাম দেখুৱাওক</string>
<string name="settings_show_shuffle_button">শ্বাফেল বুটাম</string>
<string name="settings_show_shuffle_button_desc">তলৰ সোঁফালৰ নেভিগেচন বাৰত ৰেণ্ডম ষ্টেচন প্লেবেক বুটাম দেখুৱাওক</string>

[values-az]
<string name="action_shuffle_play">Təsadüfi stansiya oxut</string>
<string name="radio_browser_unreachable">radio-browser.info hazırda əlçatan deyil</string>
<string name="settings_show_scroll_buttons">Sürüşdürmə naviqasiya düymələri</string>
<string name="settings_show_scroll_buttons_desc">Aşağı sağ naviqasiya panelində yuxarı və aşağı sürətli sürüşdürmə düymələrini göstər</string>
<string name="settings_show_shuffle_button">Qarışdırma düyməsi</string>
<string name="settings_show_shuffle_button_desc">Aşağı sağ naviqasiya panelində təsadüfi stansiya oxutma düyməsini göstər</string>

[values-be]
<string name="action_shuffle_play">Уключыць выпадковую станцыю</string>
<string name="radio_browser_unreachable">radio-browser.info зараз недаступны</string>
<string name="settings_show_scroll_buttons">Кнопкі пракруткі навігацыі</string>
<string name="settings_show_scroll_buttons_desc">Паказваць кнопкі хуткай пракруткі ўверх і ўніз на панэлі навігацыі ўнізе справа</string>
<string name="settings_show_shuffle_button">Кнопка выпадковага выбару</string>
<string name="settings_show_shuffle_button_desc">Паказваць кнопку прайгравання выпадковай станцыі на панэлі навігацыі ўнізе справа</string>

[values-bg]
<string name="action_shuffle_play">Пусни случайна станция</string>
<string name="radio_browser_unreachable">radio-browser.info в момента е недостъпен</string>
<string name="settings_show_scroll_buttons">Бутони за навигация при превъртане</string>
<string name="settings_show_scroll_buttons_desc">Показване на бутони за бързо превъртане най-горе и най-долу в долната дясна лента за навигация</string>
<string name="settings_show_shuffle_button">Бутон за разбъркване</string>
<string name="settings_show_shuffle_button_desc">Показване на бутон за възпроизвеждане на случайна станция в долната дясна лента за навигация</string>

[values-bn]
<string name="action_shuffle_play">র‍্যান্ডম স্টেশন চালান</string>
<string name="radio_browser_unreachable">radio-browser.info বর্তমানে পৌঁছানো যাচ্ছে না</string>
<string name="settings_show_scroll_buttons">স্ক্রল নেভিগেশন বোতাম</string>
<string name="settings_show_scroll_buttons_desc">নিচে ডানদিকের নেভিগেশন বারে দ্রুত উপরে ও নিচে স্ক্রল করার বোতাম দেখান</string>
<string name="settings_show_shuffle_button">শাফল বোতাম</string>
<string name="settings_show_shuffle_button_desc">নিচে ডানদিকের নেভিগেশন বারে র‍্যান্ডম স্টেশন প্লেব্যাক বোতাম দেখান</string>

[values-bs]
<string name="action_shuffle_play">Pusti nasumičnu stanicu</string>
<string name="radio_browser_unreachable">radio-browser.info trenutno nije dostupan</string>
<string name="settings_show_scroll_buttons">Dugmad za navigaciju pomicanjem</string>
<string name="settings_show_scroll_buttons_desc">Prikaži dugmad za brzo pomicanje na vrh i dno u donjoj desnoj navigacijskoj traci</string>
<string name="settings_show_shuffle_button">Dugme za nasumično</string>
<string name="settings_show_shuffle_button_desc">Prikaži dugme za reprodukciju nasumične stanice u donjoj desnoj navigacijskoj traci</string>

[values-ca]
<string name="action_shuffle_play">Reprodueix una emissora a l\'atzar</string>
<string name="radio_browser_unreachable">radio-browser.info no és accessible actualment</string>
<string name="settings_show_scroll_buttons">Botons de navegació de desplaçament</string>
<string name="settings_show_scroll_buttons_desc">Mostra els botons de desplaçament ràpid cap amunt i cap avall a la barra de navegació inferior dreta</string>
<string name="settings_show_shuffle_button">Botó aleatori</string>
<string name="settings_show_shuffle_button_desc">Mostra el botó de reproducció d\'emissores a l\'atzar a la barra de navegació inferior dreta</string>

[values-cs]
<string name="action_shuffle_play">Přehrát náhodnou stanici</string>
<string name="radio_browser_unreachable">radio-browser.info je aktuálně nedostupný</string>
<string name="settings_show_scroll_buttons">Navigační tlačítka posouvání</string>
<string name="settings_show_scroll_buttons_desc">Zobrazit tlačítka rychlého posunu nahoru a dolů v pravém dolním navigačním panelu</string>
<string name="settings_show_shuffle_button">Tlačítko náhodného přehrávání</string>
<string name="settings_show_shuffle_button_desc">Zobrazit tlačítko přehrávání náhodné stanice v pravém dolním navigačním panelu</string>

[values-da]
<string name="action_shuffle_play">Afspil tilfældig station</string>
<string name="radio_browser_unreachable">radio-browser.info kan i øjeblikket ikke nås</string>
<string name="settings_show_scroll_buttons">Rullenavigationsknapper</string>
<string name="settings_show_scroll_buttons_desc">Vis knapper til hurtig rulning til top og bund i nederste højre navigationslinje</string>
<string name="settings_show_shuffle_button">Shuffle-knap</string>
<string name="settings_show_shuffle_button_desc">Vis knap til afspilning af tilfældig station i nederste højre navigationslinje</string>

[values-de]
<string name="action_shuffle_play">Zufälligen Sender abspielen</string>
<string name="radio_browser_unreachable">radio-browser.info ist derzeit nicht erreichbar</string>
<string name="settings_show_scroll_buttons">Scroll-Navigationstasten</string>
<string name="settings_show_scroll_buttons_desc">Tasten für schnelles Scrollen nach oben und unten in der Navigationsleiste unten rechts anzeigen</string>
<string name="settings_show_shuffle_button">Zufallstaste</string>
<string name="settings_show_shuffle_button_desc">Taste für die zufällige Senderwiedergabe in der Navigationsleiste unten rechts anzeigen</string>

[values-el]
<string name="action_shuffle_play">Αναπαραγωγή τυχαίου σταθμού</string>
<string name="radio_browser_unreachable">Το radio-browser.info δεν είναι προσβάσιμο αυτήν τη στιγμή</string>
<string name="settings_show_scroll_buttons">Κουμπιά πλοήγησης κύλισης</string>
<string name="settings_show_scroll_buttons_desc">Εμφάνιση κουμπιών γρήγορης κύλισης πάνω και κάτω στη γραμμή πλοήγησης κάτω δεξιά</string>
<string name="settings_show_shuffle_button">Κουμπί τυχαίας σειράς</string>
<string name="settings_show_shuffle_button_desc">Εμφάνιση κουμπιού αναπαραγωγής τυχαίου σταθμού στη γραμμή πλοήγησης κάτω δεξιά</string>

[values-es]
<string name="action_shuffle_play">Reproducir emisora aleatoria</string>
<string name="radio_browser_unreachable">radio-browser.info no está accesible en este momento</string>
<string name="settings_show_scroll_buttons">Botones de navegación de desplazamiento</string>
<string name="settings_show_scroll_buttons_desc">Mostrar botones de desplazamiento rápido arriba y abajo en la barra de navegación inferior derecha</string>
<string name="settings_show_shuffle_button">Botón aleatorio</string>
<string name="settings_show_shuffle_button_desc">Mostrar el botón de reproducción aleatoria de emisoras en la barra de navegación inferior derecha</string>

[values-et]
<string name="action_shuffle_play">Esita juhuslik jaam</string>
<string name="radio_browser_unreachable">radio-browser.info pole praegu kättesaadav</string>
<string name="settings_show_scroll_buttons">Kerimise navigeerimisnupud</string>
<string name="settings_show_scroll_buttons_desc">Kuva all paremal asuval navigeerimisribal kiire üles- ja allakerimise nupud</string>
<string name="settings_show_shuffle_button">Juhusesituse nupp</string>
<string name="settings_show_shuffle_button_desc">Kuva all paremal asuval navigeerimisribal juhusliku jaama esitamise nupp</string>

[values-eu]
<string name="action_shuffle_play">Erreproduzitu ausazko irratia</string>
<string name="radio_browser_unreachable">radio-browser.info ezin da eskuratu une honetan</string>
<string name="settings_show_scroll_buttons">Korritzeko nabigazio-botoiak</string>
<string name="settings_show_scroll_buttons_desc">Erakutsi gora eta behera azkar korritzeko botoiak beheko eskuineko nabigazio-barran</string>
<string name="settings_show_shuffle_button">Ausazko botoia</string>
<string name="settings_show_shuffle_button_desc">Erakutsi ausazko irratia erreproduzitzeko botoia beheko eskuineko nabigazio-barran</string>

[values-fa]
<string name="action_shuffle_play">پخش تصادفی ایستگاه</string>
<string name="radio_browser_unreachable">radio-browser.info در حال حاضر در دسترس نیست</string>
<string name="settings_show_scroll_buttons">دکمه‌های پیمایش اسکرول</string>
<string name="settings_show_scroll_buttons_desc">نمایش دکمه‌های اسکرول سریع به بالا و پایین در نوار پیمایش پایین سمت راست</string>
<string name="settings_show_shuffle_button">دکمه پخش تصادفی</string>
<string name="settings_show_shuffle_button_desc">نمایش دکمه پخش تصادفی ایستگاه در نوار پیمایش پایین سمت راست</string>

[values-fi]
<string name="action_shuffle_play">Toista satunnainen asema</string>
<string name="radio_browser_unreachable">radio-browser.info ei ole tällä hetkellä tavoitettavissa</string>
<string name="settings_show_scroll_buttons">Vierityksen navigointipainikkeet</string>
<string name="settings_show_scroll_buttons_desc">Näytä nopeat ylös- ja alasvierityspainikkeet oikean alakulman navigointipalkissa</string>
<string name="settings_show_shuffle_button">Satunnaistoistopainike</string>
<string name="settings_show_shuffle_button_desc">Näytä satunnaisen aseman toistopainike oikean alakulman navigointipalkissa</string>

[values-fil]
<string name="action_shuffle_play">Magpatugtog ng random na istasyon</string>
<string name="radio_browser_unreachable">Hindi maabot ang radio-browser.info sa ngayon</string>
<string name="settings_show_scroll_buttons">Mga button sa pag-scroll</string>
<string name="settings_show_scroll_buttons_desc">Ipakita ang mga button para sa mabilis na pag-scroll pataas at pababa sa ibabang kanang navigation bar</string>
<string name="settings_show_shuffle_button">Shuffle button</string>
<string name="settings_show_shuffle_button_desc">Ipakita ang button para sa pagpapatugtog ng random na istasyon sa ibabang kanang navigation bar</string>

[values-fr]
<string name="action_shuffle_play">Lire une station aléatoire</string>
<string name="radio_browser_unreachable">radio-browser.info est actuellement injoignable</string>
<string name="settings_show_scroll_buttons">Boutons de défilement</string>
<string name="settings_show_scroll_buttons_desc">Afficher les boutons de défilement rapide vers le haut et le bas dans la barre de navigation en bas à droite</string>
<string name="settings_show_shuffle_button">Bouton aléatoire</string>
<string name="settings_show_shuffle_button_desc">Afficher le bouton de lecture aléatoire de station dans la barre de navigation en bas à droite</string>

[values-ga]
<string name="action_shuffle_play">Seinn stáisiún randamach</string>
<string name="radio_browser_unreachable">Ní féidir teacht ar radio-browser.info faoi láthair</string>
<string name="settings_show_scroll_buttons">Cnaipí nascleanúna scrollaithe</string>
<string name="settings_show_scroll_buttons_desc">Taispeáin cnaipí chun scrollaigh go tapa suas agus síos sa bharra nascleanúna ag bun ar dheis</string>
<string name="settings_show_shuffle_button">Cnaipe suaitheadh</string>
<string name="settings_show_shuffle_button_desc">Taispeáin cnaipe athsheinm stáisiúin randamaigh sa bharra nascleanúna ag bun ar dheis</string>

[values-gl]
<string name="action_shuffle_play">Reproducir emisora aleatoria</string>
<string name="radio_browser_unreachable">radio-browser.info non está accesible neste momento</string>
<string name="settings_show_scroll_buttons">Botóns de navegación de desprazamento</string>
<string name="settings_show_scroll_buttons_desc">Mostrar botóns de desprazamento rápido arriba e abaixo na barra de navegación inferior dereita</string>
<string name="settings_show_shuffle_button">Botón aleatorio</string>
<string name="settings_show_shuffle_button_desc">Mostrar o botón de reprodución aleatoria de emisoras na barra de navegación inferior dereita</string>

[values-gu]
<string name="action_shuffle_play">રેન્ડમ સ્ટેશન ચલાવો</string>
<string name="radio_browser_unreachable">radio-browser.info હાલમાં પહોંચી શકાય તેમ નથી</string>
<string name="settings_show_scroll_buttons">સ્ક્રોલ નેવિગેશન બટન</string>
<string name="settings_show_scroll_buttons_desc">નીચે જમણા નેવિગેશન બારમાં ઝડપી ઉપર અને નીચે સ્ક્રોલ કરવાના બટન બતાવો</string>
<string name="settings_show_shuffle_button">શફલ બટન</string>
<string name="settings_show_shuffle_button_desc">નીચે જમણા નેવિગેશન બારમાં રેન્ડમ સ્ટેશન પ્લેબેક બટન બતાવો</string>

[values-ha]
<string name="action_shuffle_play">Kunna tasha bazuwar</string>
<string name="radio_browser_unreachable">Ba a iya samun radio-browser.info a halin yanzu</string>
<string name="settings_show_scroll_buttons">Maɓallan kewayawa na gungurawa</string>
<string name="settings_show_scroll_buttons_desc">Nuna maɓallan gungurawa da sauri sama da ƙasa a mashin kewayawa na ƙasa dama</string>
<string name="settings_show_shuffle_button">Maɓallin shuffle</string>
<string name="settings_show_shuffle_button_desc">Nuna maɓallin kunna tasha bazuwar a mashin kewayawa na ƙasa dama</string>

[values-he]
<string name="action_shuffle_play">הפעל תחנה אקראית</string>
<string name="radio_browser_unreachable">לא ניתן להגיע אל radio-browser.info כרגע</string>
<string name="settings_show_scroll_buttons">לחצני ניווט לגלילה</string>
<string name="settings_show_scroll_buttons_desc">הצג לחצני גלילה מהירה למעלה ולמטה בסרגל הניווט התחתון הימני</string>
<string name="settings_show_shuffle_button">לחצן ערבוב</string>
<string name="settings_show_shuffle_button_desc">הצג לחצן להפעלת תחנה אקראית בסרגל הניווט התחתון הימני</string>

[values-hi]
<string name="action_shuffle_play">रैंडम स्टेशन चलाएं</string>
<string name="radio_browser_unreachable">radio-browser.info अभी उपलब्ध नहीं है</string>
<string name="settings_show_scroll_buttons">स्क्रॉल नेविगेशन बटन</string>
<string name="settings_show_scroll_buttons_desc">नीचे दाएं नेविगेशन बार में तेज़ी से ऊपर और नीचे स्क्रॉल करने के बटन दिखाएं</string>
<string name="settings_show_shuffle_button">शफ़ल बटन</string>
<string name="settings_show_shuffle_button_desc">नीचे दाएं नेविगेशन बार में रैंडम स्टेशन चलाने का बटन दिखाएं</string>

[values-hr]
<string name="action_shuffle_play">Reproduciraj nasumičnu postaju</string>
<string name="radio_browser_unreachable">radio-browser.info trenutačno nije dostupan</string>
<string name="settings_show_scroll_buttons">Navigacijski gumbi za pomicanje</string>
<string name="settings_show_scroll_buttons_desc">Prikaži gumbe za brzo pomicanje na vrh i dno u donjoj desnoj navigacijskoj traci</string>
<string name="settings_show_shuffle_button">Gumb za nasumično</string>
<string name="settings_show_shuffle_button_desc">Prikaži gumb za reprodukciju nasumične postaje u donjoj desnoj navigacijskoj traci</string>

[values-hu]
<string name="action_shuffle_play">Véletlenszerű állomás lejátszása</string>
<string name="radio_browser_unreachable">A radio-browser.info jelenleg nem érhető el</string>
<string name="settings_show_scroll_buttons">Görgető navigációs gombok</string>
<string name="settings_show_scroll_buttons_desc">Gyors görgetés fel és le gombok megjelenítése a jobb alsó navigációs sávban</string>
<string name="settings_show_shuffle_button">Véletlenszerű gomb</string>
<string name="settings_show_shuffle_button_desc">Véletlenszerű állomás lejátszása gomb megjelenítése a jobb alsó navigációs sávban</string>

[values-hy]
<string name="action_shuffle_play">Միացնել պատահական կայան</string>
<string name="radio_browser_unreachable">radio-browser.info-ն այժմ հասանելի չէ</string>
<string name="settings_show_scroll_buttons">Ոլորման նավիգացիոն կոճակներ</string>
<string name="settings_show_scroll_buttons_desc">Ցուցադրել վերև և ներքև արագ ոլորման կոճակները ներքևի աջ նավիգացիոն վահանակում</string>
<string name="settings_show_shuffle_button">Խառնելու կոճակ</string>
<string name="settings_show_shuffle_button_desc">Ցուցադրել պատահական կայանի նվագարկման կոճակը ներքևի աջ նավիգացիոն վահանակում</string>

[values-id]
<string name="action_shuffle_play">Putar stasiun acak</string>
<string name="radio_browser_unreachable">radio-browser.info saat ini tidak dapat dijangkau</string>
<string name="settings_show_scroll_buttons">Tombol navigasi gulir</string>
<string name="settings_show_scroll_buttons_desc">Tampilkan tombol gulir cepat ke atas dan ke bawah di bilah navigasi kanan bawah</string>
<string name="settings_show_shuffle_button">Tombol acak</string>
<string name="settings_show_shuffle_button_desc">Tampilkan tombol pemutaran stasiun acak di bilah navigasi kanan bawah</string>

[values-ig]
<string name="action_shuffle_play">Kpọọ ọdụ na-enweghị usoro</string>
<string name="radio_browser_unreachable">Enweghị ike iru radio-browser.info ugbu a</string>
<string name="settings_show_scroll_buttons">Bọtịnụ ngagharị nsoroụzọ</string>
<string name="settings_show_scroll_buttons_desc">Gosi bọtịnụ ngagharị ngwa ngwa gaa n\'elu na n\'ala na ogwe nsoroụzọ ala aka nri</string>
<string name="settings_show_shuffle_button">Bọtịnụ ịgwakọta</string>
<string name="settings_show_shuffle_button_desc">Gosi bọtịnụ ịkpọ ọdụ na-enweghị usoro na ogwe nsoroụzọ ala aka nri</string>

[values-in]
<string name="action_shuffle_play">Putar stasiun acak</string>
<string name="radio_browser_unreachable">radio-browser.info saat ini tidak dapat dijangkau</string>
<string name="settings_show_scroll_buttons">Tombol navigasi gulir</string>
<string name="settings_show_scroll_buttons_desc">Tampilkan tombol gulir cepat ke atas dan ke bawah di bilah navigasi kanan bawah</string>
<string name="settings_show_shuffle_button">Tombol acak</string>
<string name="settings_show_shuffle_button_desc">Tampilkan tombol pemutaran stasiun acak di bilah navigasi kanan bawah</string>

[values-is]
<string name="action_shuffle_play">Spila handahófskennda stöð</string>
<string name="radio_browser_unreachable">Ekki næst í radio-browser.info eins og er</string>
<string name="settings_show_scroll_buttons">Skrunhnappar fyrir leiðsögn</string>
<string name="settings_show_scroll_buttons_desc">Sýna hnappa til að skruna hratt upp og niður í neðri hægri leiðsögustiku</string>
<string name="settings_show_shuffle_button">Stokkunarhnappur</string>
<string name="settings_show_shuffle_button_desc">Sýna hnapp til að spila handahófskennda stöð í neðri hægri leiðsögustiku</string>

[values-it]
<string name="action_shuffle_play">Riproduci stazione casuale</string>
<string name="radio_browser_unreachable">radio-browser.info non è al momento raggiungibile</string>
<string name="settings_show_scroll_buttons">Pulsanti di navigazione a scorrimento</string>
<string name="settings_show_scroll_buttons_desc">Mostra i pulsanti di scorrimento rapido in alto e in basso nella barra di navigazione in basso a destra</string>
<string name="settings_show_shuffle_button">Pulsante casuale</string>
<string name="settings_show_shuffle_button_desc">Mostra il pulsante di riproduzione stazione casuale nella barra di navigazione in basso a destra</string>

[values-iw]
<string name="action_shuffle_play">הפעל תחנה אקראית</string>
<string name="radio_browser_unreachable">לא ניתן להגיע אל radio-browser.info כרגע</string>
<string name="settings_show_scroll_buttons">לחצני ניווט לגלילה</string>
<string name="settings_show_scroll_buttons_desc">הצג לחצני גלילה מהירה למעלה ולמטה בסרגל הניווט התחתון הימני</string>
<string name="settings_show_shuffle_button">לחצן ערבוב</string>
<string name="settings_show_shuffle_button_desc">הצג לחצן להפעלת תחנה אקראית בסרגל הניווט התחתון הימני</string>

[values-ja]
<string name="action_shuffle_play">ランダムな放送局を再生</string>
<string name="radio_browser_unreachable">現在 radio-browser.info に接続できません</string>
<string name="settings_show_scroll_buttons">スクロールナビゲーションボタン</string>
<string name="settings_show_scroll_buttons_desc">右下のナビゲーションバーに素早く上へ・下へスクロールするボタンを表示</string>
<string name="settings_show_shuffle_button">シャッフルボタン</string>
<string name="settings_show_shuffle_button_desc">右下のナビゲーションバーにランダムな放送局の再生ボタンを表示</string>

[values-ji]
<string name="action_shuffle_play">שפּילן צופֿעליקע סטאַנציע</string>
<string name="radio_browser_unreachable">radio-browser.info איז איצט נישט דערגרייכלעך</string>
<string name="settings_show_scroll_buttons">מעגילע נאַוויגאַציע קנעפּלעך</string>
<string name="settings_show_scroll_buttons_desc">ווײַזן קנעפּלעך פֿאַר שנעל סקראָלן אַרויף און אַראָפּ אין דער רעכטער אונטערשטער נאַוויגאַציע באַר</string>
<string name="settings_show_shuffle_button">מיש-קנעפּל</string>
<string name="settings_show_shuffle_button_desc">ווײַזן קנעפּל פֿאַר שפּילן אַ צופֿעליקע סטאַנציע אין דער רעכטער אונטערשטער נאַוויגאַציע באַר</string>

[values-ka]
<string name="action_shuffle_play">შემთხვევითი სადგურის ჩართვა</string>
<string name="radio_browser_unreachable">radio-browser.info ამჟამად მიუწვდომელია</string>
<string name="settings_show_scroll_buttons">გადახვევის ნავიგაციის ღილაკები</string>
<string name="settings_show_scroll_buttons_desc">აჩვენეთ ზევით და ქვევით სწრაფი გადახვევის ღილაკები ქვედა მარჯვენა ნავიგაციის ზოლში</string>
<string name="settings_show_shuffle_button">შერევის ღილაკი</string>
<string name="settings_show_shuffle_button_desc">აჩვენეთ შემთხვევითი სადგურის დაკვრის ღილაკი ქვედა მარჯვენა ნავიგაციის ზოლში</string>

[values-kk]
<string name="action_shuffle_play">Кездейсоқ станцияны қосу</string>
<string name="radio_browser_unreachable">radio-browser.info қазір қолжетімсіз</string>
<string name="settings_show_scroll_buttons">Айналдыру шарлау түймелері</string>
<string name="settings_show_scroll_buttons_desc">Төменгі оң жақ шарлау жолағында жоғары және төмен жылдам айналдыру түймелерін көрсету</string>
<string name="settings_show_shuffle_button">Араластыру түймесі</string>
<string name="settings_show_shuffle_button_desc">Төменгі оң жақ шарлау жолағында кездейсоқ станцияны ойнату түймесін көрсету</string>

[values-km]
<string name="action_shuffle_play">ចាក់ស្ថានីយចៃដន្យ</string>
<string name="radio_browser_unreachable">មិនអាចទាក់ទង radio-browser.info បានទេនៅពេលនេះ</string>
<string name="settings_show_scroll_buttons">ប៊ូតុងរុករករមូរ</string>
<string name="settings_show_scroll_buttons_desc">បង្ហាញប៊ូតុងរមូរឡើងលើ និងចុះក្រោមរហ័សនៅក្នុងរបាររុករកខាងស្តាំក្រោម</string>
<string name="settings_show_shuffle_button">ប៊ូតុងសាប់</string>
<string name="settings_show_shuffle_button_desc">បង្ហាញប៊ូតុងចាក់ស្ថានីយចៃដន្យនៅក្នុងរបាររុករកខាងស្តាំក្រោម</string>

[values-kn]
<string name="action_shuffle_play">ಯಾದೃಚ್ಛಿಕ ನಿಲ್ದಾಣ ಪ್ಲೇ ಮಾಡಿ</string>
<string name="radio_browser_unreachable">radio-browser.info ಪ್ರಸ್ತುತ ಸಂಪರ್ಕಿಸಲು ಸಾಧ್ಯವಿಲ್ಲ</string>
<string name="settings_show_scroll_buttons">ಸ್ಕ್ರೋಲ್ ನ್ಯಾವಿಗೇಷನ್ ಬಟನ್‌ಗಳು</string>
<string name="settings_show_scroll_buttons_desc">ಕೆಳಗಿನ ಬಲ ನ್ಯಾವಿಗೇಷನ್ ಬಾರ್‌ನಲ್ಲಿ ತ್ವರಿತ ಮೇಲಕ್ಕೆ ಮತ್ತು ಕೆಳಕ್ಕೆ ಸ್ಕ್ರೋಲ್ ಬಟನ್‌ಗಳನ್ನು ತೋರಿಸಿ</string>
<string name="settings_show_shuffle_button">ಷಫಲ್ ಬಟನ್</string>
<string name="settings_show_shuffle_button_desc">ಕೆಳಗಿನ ಬಲ ನ್ಯಾವಿಗೇಷನ್ ಬಾರ್‌ನಲ್ಲಿ ಯಾದೃಚ್ಛಿಕ ನಿಲ್ದಾಣ ಪ್ಲೇಬ್ಯಾಕ್ ಬಟನ್ ತೋರಿಸಿ</string>

[values-ko]
<string name="action_shuffle_play">임의 방송국 재생</string>
<string name="radio_browser_unreachable">현재 radio-browser.info에 연결할 수 없습니다</string>
<string name="settings_show_scroll_buttons">스크롤 탐색 버튼</string>
<string name="settings_show_scroll_buttons_desc">오른쪽 하단 탐색 모음에 빠른 위로 및 아래로 스크롤 버튼 표시</string>
<string name="settings_show_shuffle_button">셔플 버튼</string>
<string name="settings_show_shuffle_button_desc">오른쪽 하단 탐색 모음에 임의 방송국 재생 버튼 표시</string>

[values-ky]
<string name="action_shuffle_play">Кокус станцияны ойнотуу</string>
<string name="radio_browser_unreachable">radio-browser.info учурда жеткиликсиз</string>
<string name="settings_show_scroll_buttons">Жылдыруу навигация баскычтары</string>
<string name="settings_show_scroll_buttons_desc">Төмөнкү оң навигация тилкесинде өйдө жана ылдый тез жылдыруу баскычтарын көрсөтүү</string>
<string name="settings_show_shuffle_button">Аралаштыруу баскычы</string>
<string name="settings_show_shuffle_button_desc">Төмөнкү оң навигация тилкесинде кокус станцияны ойнотуу баскычын көрсөтүү</string>

[values-lo]
<string name="action_shuffle_play">ຫຼິ້ນສະຖານີແບບສຸ່ມ</string>
<string name="radio_browser_unreachable">ບໍ່ສາມາດເຂົ້າເຖິງ radio-browser.info ໄດ້ໃນຂະນະນີ້</string>
<string name="settings_show_scroll_buttons">ປຸ່ມນຳທາງແບບເລື່ອນ</string>
<string name="settings_show_scroll_buttons_desc">ສະແດງປຸ່ມເລື່ອນຂຶ້ນ ແລະ ເລື່ອນລົງໄວໃນແຖບນຳທາງດ້ານລຸ່ມຂວາ</string>
<string name="settings_show_shuffle_button">ປຸ່ມສຸ່ມ</string>
<string name="settings_show_shuffle_button_desc">ສະແດງປຸ່ມຫຼິ້ນສະຖານີແບບສຸ່ມໃນແຖບນຳທາງດ້ານລຸ່ມຂວາ</string>

[values-lt]
<string name="action_shuffle_play">Leisti atsitiktinę stotį</string>
<string name="radio_browser_unreachable">radio-browser.info šiuo metu nepasiekiamas</string>
<string name="settings_show_scroll_buttons">Slinkties naršymo mygtukai</string>
<string name="settings_show_scroll_buttons_desc">Rodyti greito slinkimo aukštyn ir žemyn mygtukus apatinėje dešinėje naršymo juostoje</string>
<string name="settings_show_shuffle_button">Maišymo mygtukas</string>
<string name="settings_show_shuffle_button_desc">Rodyti atsitiktinės stoties atkūrimo mygtuką apatinėje dešinėje naršymo juostoje</string>

[values-lv]
<string name="action_shuffle_play">Atskaņot nejaušu staciju</string>
<string name="radio_browser_unreachable">radio-browser.info pašlaik nav sasniedzams</string>
<string name="settings_show_scroll_buttons">Ritināšanas navigācijas pogas</string>
<string name="settings_show_scroll_buttons_desc">Rādīt ātrās ritināšanas uz augšu un leju pogas apakšējā labajā navigācijas joslā</string>
<string name="settings_show_shuffle_button">Jaukšanas poga</string>
<string name="settings_show_shuffle_button_desc">Rādīt nejaušas stacijas atskaņošanas pogu apakšējā labajā navigācijas joslā</string>

[values-mk]
<string name="action_shuffle_play">Пушти случајна станица</string>
<string name="radio_browser_unreachable">radio-browser.info моментално е недостапен</string>
<string name="settings_show_scroll_buttons">Копчиња за навигација со лизгање</string>
<string name="settings_show_scroll_buttons_desc">Прикажи копчиња за брзо лизгање нагоре и надолу во долната десна лента за навигација</string>
<string name="settings_show_shuffle_button">Копче за мешање</string>
<string name="settings_show_shuffle_button_desc">Прикажи копче за репродукција на случајна станица во долната десна лента за навигација</string>

[values-ml]
<string name="action_shuffle_play">റാൻഡം സ്റ്റേഷൻ പ്ലേ ചെയ്യുക</string>
<string name="radio_browser_unreachable">radio-browser.info നിലവിൽ ലഭ്യമല്ല</string>
<string name="settings_show_scroll_buttons">സ്ക്രോൾ നാവിഗേഷൻ ബട്ടണുകൾ</string>
<string name="settings_show_scroll_buttons_desc">താഴെ വലത് നാവിഗേഷൻ ബാറിൽ വേഗത്തിൽ മുകളിലേക്കും താഴേക്കും സ്ക്രോൾ ചെയ്യാനുള്ള ബട്ടണുകൾ കാണിക്കുക</string>
<string name="settings_show_shuffle_button">ഷഫിൾ ബട്ടൺ</string>
<string name="settings_show_shuffle_button_desc">താഴെ വലത് നാവിഗേഷൻ ബാറിൽ റാൻഡം സ്റ്റേഷൻ പ്ലേബാക്ക് ബട്ടൺ കാണിക്കുക</string>

[values-mn]
<string name="action_shuffle_play">Санамсаргүй станц тоглуулах</string>
<string name="radio_browser_unreachable">radio-browser.info одоогоор холбогдохгүй байна</string>
<string name="settings_show_scroll_buttons">Гүйлгэх навигацийн товчлуурууд</string>
<string name="settings_show_scroll_buttons_desc">Баруун доод навигацийн самбарт дээш болон доош хурдан гүйлгэх товчийг харуулах</string>
<string name="settings_show_shuffle_button">Холих товчлуур</string>
<string name="settings_show_shuffle_button_desc">Баруун доод навигацийн самбарт санамсаргүй станц тоглуулах товчийг харуулах</string>

[values-mr]
<string name="action_shuffle_play">यादृच्छिक स्टेशन प्ले करा</string>
<string name="radio_browser_unreachable">radio-browser.info सध्या पोहोचण्यायोग्य नाही</string>
<string name="settings_show_scroll_buttons">स्क्रोल नेव्हिगेशन बटणे</string>
<string name="settings_show_scroll_buttons_desc">तळाशी उजव्या नेव्हिगेशन बारमध्ये पटकन वर आणि खाली स्क्रोल करण्याची बटणे दाखवा</string>
<string name="settings_show_shuffle_button">शफल बटण</string>
<string name="settings_show_shuffle_button_desc">तळाशी उजव्या नेव्हिगेशन बारमध्ये यादृच्छिक स्टेशन प्लेबॅक बटण दाखवा</string>

[values-ms]
<string name="action_shuffle_play">Mainkan stesen rawak</string>
<string name="radio_browser_unreachable">radio-browser.info tidak dapat dihubungi buat masa ini</string>
<string name="settings_show_scroll_buttons">Butang navigasi tatal</string>
<string name="settings_show_scroll_buttons_desc">Tunjukkan butang tatal pantas ke atas dan ke bawah di bar navigasi kanan bawah</string>
<string name="settings_show_shuffle_button">Butang kocok</string>
<string name="settings_show_shuffle_button_desc">Tunjukkan butang main balik stesen rawak di bar navigasi kanan bawah</string>

[values-mt]
<string name="action_shuffle_play">Daqq stazzjon każwali</string>
<string name="radio_browser_unreachable">radio-browser.info bħalissa ma jistax jintlaħaq</string>
<string name="settings_show_scroll_buttons">Buttuni tan-navigazzjoni tal-iscroll</string>
<string name="settings_show_scroll_buttons_desc">Uri buttuni għal scroll malajr \'il fuq u \'l isfel fil-bar tan-navigazzjoni t\'isfel fuq il-lemin</string>
<string name="settings_show_shuffle_button">Buttuna shuffle</string>
<string name="settings_show_shuffle_button_desc">Uri l-buttuna tal-plejbek ta\' stazzjon każwali fil-bar tan-navigazzjoni t\'isfel fuq il-lemin</string>

[values-my]
<string name="action_shuffle_play">ကျပန်းဌာန ဖွင့်ရန်</string>
<string name="radio_browser_unreachable">radio-browser.info ကို လောလောဆယ် ဆက်သွယ်၍မရပါ</string>
<string name="settings_show_scroll_buttons">ရွှေ့ရန် လမ်းညွှန်ခလုတ်များ</string>
<string name="settings_show_scroll_buttons_desc">ညာဘက်အောက်ခြေ လမ်းညွှန်ဘားတွင် အပေါ်နှင့်အောက် မြန်မြန်ရွှေ့ရန် ခလုတ်များကို ပြပါ</string>
<string name="settings_show_shuffle_button">Shuffle ခလုတ်</string>
<string name="settings_show_shuffle_button_desc">ညာဘက်အောက်ခြေ လမ်းညွှန်ဘားတွင် ကျပန်းဌာန ဖွင့်ခြင်းခလုတ်ကို ပြပါ</string>

[values-nb]
<string name="action_shuffle_play">Spill tilfeldig stasjon</string>
<string name="radio_browser_unreachable">radio-browser.info er for øyeblikket ikke tilgjengelig</string>
<string name="settings_show_scroll_buttons">Rullenavigasjonsknapper</string>
<string name="settings_show_scroll_buttons_desc">Vis knapper for rask rulling opp og ned nederst til høyre på navigasjonslinjen</string>
<string name="settings_show_shuffle_button">Shuffle-knapp</string>
<string name="settings_show_shuffle_button_desc">Vis knapp for tilfeldig stasjonsavspilling nederst til høyre på navigasjonslinjen</string>

[values-ne]
<string name="action_shuffle_play">अनियमित स्टेसन बजाउनुहोस्</string>
<string name="radio_browser_unreachable">radio-browser.info हाल पहुँचयोग्य छैन</string>
<string name="settings_show_scroll_buttons">स्क्रोल नेभिगेसन बटनहरू</string>
<string name="settings_show_scroll_buttons_desc">तल दायाँ नेभिगेसन पट्टीमा छिटो माथि र तल स्क्रोल गर्ने बटनहरू देखाउनुहोस्</string>
<string name="settings_show_shuffle_button">सफल बटन</string>
<string name="settings_show_shuffle_button_desc">तल दायाँ नेभिगेसन पट्टीमा अनियमित स्टेसन बजाउने बटन देखाउनुहोस्</string>

[values-nl]
<string name="action_shuffle_play">Willekeurige zender afspelen</string>
<string name="radio_browser_unreachable">radio-browser.info is momenteel niet bereikbaar</string>
<string name="settings_show_scroll_buttons">Scrollnavigatieknoppen</string>
<string name="settings_show_scroll_buttons_desc">Knoppen voor snel omhoog en omlaag scrollen tonen in de navigatiebalk rechtsonder</string>
<string name="settings_show_shuffle_button">Shuffleknop</string>
<string name="settings_show_shuffle_button_desc">Knop voor willekeurige zenderweergave tonen in de navigatiebalk rechtsonder</string>

[values-nn]
<string name="action_shuffle_play">Spel tilfeldig stasjon</string>
<string name="radio_browser_unreachable">radio-browser.info er for tida ikkje tilgjengeleg</string>
<string name="settings_show_scroll_buttons">Rullenavigasjonsknappar</string>
<string name="settings_show_scroll_buttons_desc">Vis knappar for rask rulling opp og ned nedst til høgre på navigasjonslinja</string>
<string name="settings_show_shuffle_button">Shuffle-knapp</string>
<string name="settings_show_shuffle_button_desc">Vis knapp for tilfeldig stasjonsavspeling nedst til høgre på navigasjonslinja</string>

[values-or]
<string name="action_shuffle_play">ରାଣ୍ଡମ ଷ୍ଟେସନ୍ ଚଲାନ୍ତୁ</string>
<string name="radio_browser_unreachable">radio-browser.info ବର୍ତ୍ତମାନ ଉପଲବ୍ଧ ନାହିଁ</string>
<string name="settings_show_scroll_buttons">ସ୍କ୍ରୋଲ୍ ନାଭିଗେସନ୍ ବଟନ୍</string>
<string name="settings_show_scroll_buttons_desc">ତଳ ଡାହାଣ ନାଭିଗେସନ୍ ବାର୍‌ରେ ଶୀଘ୍ର ଉପରେ ଏବଂ ତଳେ ସ୍କ୍ରୋଲ୍ କରିବା ବଟନ୍ ଦେଖାନ୍ତୁ</string>
<string name="settings_show_shuffle_button">ଶଫଲ୍ ବଟନ୍</string>
<string name="settings_show_shuffle_button_desc">ତଳ ଡାହାଣ ନାଭିଗେସନ୍ ବାର୍‌ରେ ରାଣ୍ଡମ ଷ୍ଟେସନ୍ ପ୍ଲେବ୍ୟାକ୍ ବଟନ୍ ଦେଖାନ୍ତୁ</string>

[values-pa]
<string name="action_shuffle_play">ਬੇਤਰਤੀਬ ਸਟੇਸ਼ਨ ਚਲਾਓ</string>
<string name="radio_browser_unreachable">radio-browser.info ਇਸ ਵੇਲੇ ਪਹੁੰਚਯੋਗ ਨਹੀਂ ਹੈ</string>
<string name="settings_show_scroll_buttons">ਸਕ੍ਰੋਲ ਨੈਵੀਗੇਸ਼ਨ ਬਟਨ</string>
<string name="settings_show_scroll_buttons_desc">ਹੇਠਾਂ ਸੱਜੇ ਨੈਵੀਗੇਸ਼ਨ ਪੱਟੀ ਵਿੱਚ ਤੇਜ਼ ਉੱਪਰ ਅਤੇ ਹੇਠਾਂ ਸਕ੍ਰੋਲ ਕਰਨ ਵਾਲੇ ਬਟਨ ਦਿਖਾਓ</string>
<string name="settings_show_shuffle_button">ਸ਼ਫਲ ਬਟਨ</string>
<string name="settings_show_shuffle_button_desc">ਹੇਠਾਂ ਸੱਜੇ ਨੈਵੀਗੇਸ਼ਨ ਪੱਟੀ ਵਿੱਚ ਬੇਤਰਤੀਬ ਸਟੇਸ਼ਨ ਪਲੇਬੈਕ ਬਟਨ ਦਿਖਾਓ</string>

[values-pl]
<string name="action_shuffle_play">Odtwórz losową stację</string>
<string name="radio_browser_unreachable">radio-browser.info jest obecnie nieosiągalny</string>
<string name="settings_show_scroll_buttons">Przyciski nawigacji przewijania</string>
<string name="settings_show_scroll_buttons_desc">Pokaż przyciski szybkiego przewijania w górę i w dół w prawym dolnym pasku nawigacji</string>
<string name="settings_show_shuffle_button">Przycisk losowania</string>
<string name="settings_show_shuffle_button_desc">Pokaż przycisk losowego odtwarzania stacji w prawym dolnym pasku nawigacji</string>

[values-ps]
<string name="action_shuffle_play">تصادفي سټېشن غږول</string>
<string name="radio_browser_unreachable">radio-browser.info اوس مهال د لاسرسي وړ نه دی</string>
<string name="settings_show_scroll_buttons">د سکرول نیویګیشن تڼۍ</string>
<string name="settings_show_scroll_buttons_desc">په لاندې ښي نیویګیشن بار کې پورته او ښکته د چټک سکرول تڼۍ وښایاست</string>
<string name="settings_show_shuffle_button">د شفل تڼۍ</string>
<string name="settings_show_shuffle_button_desc">په لاندې ښي نیویګیشن بار کې د تصادفي سټېشن غږولو تڼۍ وښایاست</string>

[values-pt]
<string name="action_shuffle_play">Reproduzir estação aleatória</string>
<string name="radio_browser_unreachable">radio-browser.info está atualmente inacessível</string>
<string name="settings_show_scroll_buttons">Botões de navegação de deslocamento</string>
<string name="settings_show_scroll_buttons_desc">Mostrar botões de deslocamento rápido para cima e para baixo na barra de navegação inferior direita</string>
<string name="settings_show_shuffle_button">Botão aleatório</string>
<string name="settings_show_shuffle_button_desc">Mostrar botão de reprodução aleatória de estações na barra de navegação inferior direita</string>

[values-pt-rBR]
<string name="action_shuffle_play">Reproduzir estação aleatória</string>
<string name="radio_browser_unreachable">radio-browser.info está atualmente inacessível</string>
<string name="settings_show_scroll_buttons">Botões de navegação de rolagem</string>
<string name="settings_show_scroll_buttons_desc">Mostrar botões de rolagem rápida para cima e para baixo na barra de navegação inferior direita</string>
<string name="settings_show_shuffle_button">Botão aleatório</string>
<string name="settings_show_shuffle_button_desc">Mostrar botão de reprodução aleatória de estações na barra de navegação inferior direita</string>

[values-rm]
<string name="action_shuffle_play">Far ir in emettur casual</string>
<string name="radio_browser_unreachable">radio-browser.info n\'è actualmain betg cuntanschibel</string>
<string name="settings_show_scroll_buttons">Buttuns da navigaziun per scrollar</string>
<string name="settings_show_scroll_buttons_desc">Mussar buttuns per scrollar svelt ensi ed engiu en laTravaglia da navigaziun sutvart a dretga</string>
<string name="settings_show_shuffle_button">Buttuna casuala</string>
<string name="settings_show_shuffle_button_desc">Mussar il buttun per far ir in emettur casual en la travaglia da navigaziun sutvart a dretga</string>

[values-ro]
<string name="action_shuffle_play">Redă un post aleatoriu</string>
<string name="radio_browser_unreachable">radio-browser.info este indisponibil momentan</string>
<string name="settings_show_scroll_buttons">Butoane de navigare prin derulare</string>
<string name="settings_show_scroll_buttons_desc">Afișează butoane pentru derulare rapidă în sus și în jos în bara de navigare din dreapta jos</string>
<string name="settings_show_shuffle_button">Buton de amestecare</string>
<string name="settings_show_shuffle_button_desc">Afișează butonul de redare aleatorie a posturilor în bara de navigare din dreapta jos</string>

[values-ru]
<string name="action_shuffle_play">Включить случайную станцию</string>
<string name="radio_browser_unreachable">radio-browser.info сейчас недоступен</string>
<string name="settings_show_scroll_buttons">Кнопки навигации прокрутки</string>
<string name="settings_show_scroll_buttons_desc">Показывать кнопки быстрой прокрутки вверх и вниз на панели навигации внизу справа</string>
<string name="settings_show_shuffle_button">Кнопка случайного выбора</string>
<string name="settings_show_shuffle_button_desc">Показывать кнопку воспроизведения случайной станции на панели навигации внизу справа</string>

[values-si]
<string name="action_shuffle_play">අහඹු නාලිකාවක් වාදනය කරන්න</string>
<string name="radio_browser_unreachable">radio-browser.info දැනට සම්බන්ධ කළ නොහැක</string>
<string name="settings_show_scroll_buttons">අනුචලන සංචාලන බොත්තම්</string>
<string name="settings_show_scroll_buttons_desc">පහළ දකුණු සංචාලන තීරුවේ ඉක්මනින් ඉහළට සහ පහළට අනුචලන බොත්තම් පෙන්වන්න</string>
<string name="settings_show_shuffle_button">කලවම් බොත්තම</string>
<string name="settings_show_shuffle_button_desc">පහළ දකුණු සංචාලන තීරුවේ අහඹු නාලිකා වාදන බොත්තම පෙන්වන්න</string>

[values-sk]
<string name="action_shuffle_play">Prehrať náhodnú stanicu</string>
<string name="radio_browser_unreachable">radio-browser.info je momentálne nedostupný</string>
<string name="settings_show_scroll_buttons">Navigačné tlačidlá posúvania</string>
<string name="settings_show_scroll_buttons_desc">Zobraziť tlačidlá rýchleho posunu nahor a nadol v pravom dolnom navigačnom paneli</string>
<string name="settings_show_shuffle_button">Tlačidlo náhodného prehrávania</string>
<string name="settings_show_shuffle_button_desc">Zobraziť tlačidlo prehrávania náhodnej stanice v pravom dolnom navigačnom paneli</string>

[values-sl]
<string name="action_shuffle_play">Predvajaj naključno postajo</string>
<string name="radio_browser_unreachable">radio-browser.info trenutno ni dosegljiv</string>
<string name="settings_show_scroll_buttons">Navigacijski gumbi za drsenje</string>
<string name="settings_show_scroll_buttons_desc">Prikaži gumba za hitro pomikanje gor in dol v spodnji desni vrstici za krmarjenje</string>
<string name="settings_show_shuffle_button">Gumb za naključno</string>
<string name="settings_show_shuffle_button_desc">Prikaži gumb za predvajanje naključne postaje v spodnji desni vrstici za krmarjenje</string>

[values-sq]
<string name="action_shuffle_play">Luaj stacion të rastësishëm</string>
<string name="radio_browser_unreachable">radio-browser.info nuk mund të arrihet për momentin</string>
<string name="settings_show_scroll_buttons">Butona navigimi për lëvizje</string>
<string name="settings_show_scroll_buttons_desc">Shfaq butonat për lëvizje të shpejtë lart e poshtë në shiritin e navigimit poshtë djathtas</string>
<string name="settings_show_shuffle_button">Butoni i rastësishëm</string>
<string name="settings_show_shuffle_button_desc">Shfaq butonin për riprodhim të stacionit të rastësishëm në shiritin e navigimit poshtë djathtas</string>

[values-sr]
<string name="action_shuffle_play">Пусти насумичну станицу</string>
<string name="radio_browser_unreachable">radio-browser.info тренутно није доступан</string>
<string name="settings_show_scroll_buttons">Дугмад за навигацију померањем</string>
<string name="settings_show_scroll_buttons_desc">Прикажи дугмад за брзо померање на врх и дно у доњој десној траци за навигацију</string>
<string name="settings_show_shuffle_button">Дугме за насумично</string>
<string name="settings_show_shuffle_button_desc">Прикажи дугме за репродукцију насумичне станице у доњој десној траци за навигацију</string>

[values-sv]
<string name="action_shuffle_play">Spela slumpmässig station</string>
<string name="radio_browser_unreachable">radio-browser.info går inte att nå för närvarande</string>
<string name="settings_show_scroll_buttons">Rullningsnavigeringsknappar</string>
<string name="settings_show_scroll_buttons_desc">Visa knappar för snabb rullning upp och ned i det nedre högra navigeringsfältet</string>
<string name="settings_show_shuffle_button">Shuffle-knapp</string>
<string name="settings_show_shuffle_button_desc">Visa knapp för slumpmässig stationsuppspelning i det nedre högra navigeringsfältet</string>

[values-sw]
<string name="action_shuffle_play">Cheza kituo nasibu</string>
<string name="radio_browser_unreachable">radio-browser.info haipatikani kwa sasa</string>
<string name="settings_show_scroll_buttons">Vitufe vya kusogeza vya urambazaji</string>
<string name="settings_show_scroll_buttons_desc">Onyesha vitufe vya kusogeza haraka juu na chini katika upau wa urambazaji wa chini kulia</string>
<string name="settings_show_shuffle_button">Kitufe cha kuchanganya</string>
<string name="settings_show_shuffle_button_desc">Onyesha kitufe cha kucheza kituo nasibu katika upau wa urambazaji wa chini kulia</string>

[values-ta]
<string name="action_shuffle_play">சீரற்ற நிலையத்தை இயக்கு</string>
<string name="radio_browser_unreachable">radio-browser.info தற்போது அணுக முடியவில்லை</string>
<string name="settings_show_scroll_buttons">உருள் வழிசெலுத்தல் பொத்தான்கள்</string>
<string name="settings_show_scroll_buttons_desc">கீழ் வலது வழிசெலுத்தல் பட்டியில் வேகமாக மேலே மற்றும் கீழே உருளும் பொத்தான்களைக் காட்டு</string>
<string name="settings_show_shuffle_button">கலக்கு பொத்தான்</string>
<string name="settings_show_shuffle_button_desc">கீழ் வலது வழிசெலுத்தல் பட்டியில் சீரற்ற நிலைய இயக்கப் பொத்தானைக் காட்டு</string>

[values-te]
<string name="action_shuffle_play">యాదృచ్ఛిక స్టేషన్ ప్లే చేయి</string>
<string name="radio_browser_unreachable">radio-browser.info ప్రస్తుతం చేరుకోలేని స్థితిలో ఉంది</string>
<string name="settings_show_scroll_buttons">స్క్రోల్ నావిగేషన్ బటన్‌లు</string>
<string name="settings_show_scroll_buttons_desc">దిగువ కుడి నావిగేషన్ బార్‌లో త్వరగా పైకి మరియు క్రిందికి స్క్రోల్ చేసే బటన్‌లను చూపు</string>
<string name="settings_show_shuffle_button">షఫుల్ బటన్</string>
<string name="settings_show_shuffle_button_desc">దిగువ కుడి నావిగేషన్ బార్‌లో యాదృచ్ఛిక స్టేషన్ ప్లేబ్యాక్ బటన్‌ను చూపు</string>

[values-th]
<string name="action_shuffle_play">เล่นสถานีแบบสุ่ม</string>
<string name="radio_browser_unreachable">ขณะนี้ไม่สามารถติดต่อ radio-browser.info ได้</string>
<string name="settings_show_scroll_buttons">ปุ่มนำทางแบบเลื่อน</string>
<string name="settings_show_scroll_buttons_desc">แสดงปุ่มเลื่อนขึ้นและเลื่อนลงอย่างรวดเร็วในแถบนำทางด้านล่างขวา</string>
<string name="settings_show_shuffle_button">ปุ่มสุ่ม</string>
<string name="settings_show_shuffle_button_desc">แสดงปุ่มเล่นสถานีแบบสุ่มในแถบนำทางด้านล่างขวา</string>

[values-tr]
<string name="action_shuffle_play">Rastgele istasyon çal</string>
<string name="radio_browser_unreachable">radio-browser.info şu anda erişilebilir değil</string>
<string name="settings_show_scroll_buttons">Kaydırma gezinme düğmeleri</string>
<string name="settings_show_scroll_buttons_desc">Sağ alt gezinme çubuğunda hızlı yukarı ve aşağı kaydırma düğmelerini göster</string>
<string name="settings_show_shuffle_button">Karıştır düğmesi</string>
<string name="settings_show_shuffle_button_desc">Sağ alt gezinme çubuğunda rastgele istasyon çalma düğmesini göster</string>

[values-uk]
<string name="action_shuffle_play">Увімкнути випадкову станцію</string>
<string name="radio_browser_unreachable">radio-browser.info наразі недоступний</string>
<string name="settings_show_scroll_buttons">Кнопки навігації прокручування</string>
<string name="settings_show_scroll_buttons_desc">Показувати кнопки швидкого прокручування вгору та вниз на панелі навігації внизу праворуч</string>
<string name="settings_show_shuffle_button">Кнопка випадкового вибору</string>
<string name="settings_show_shuffle_button_desc">Показувати кнопку відтворення випадкової станції на панелі навігації внизу праворуч</string>

[values-ur]
<string name="action_shuffle_play">بے ترتیب اسٹیشن چلائیں</string>
<string name="radio_browser_unreachable">radio-browser.info فی الحال قابل رسائی نہیں ہے</string>
<string name="settings_show_scroll_buttons">اسکرول نیویگیشن بٹن</string>
<string name="settings_show_scroll_buttons_desc">نیچے دائیں نیویگیشن بار میں تیزی سے اوپر اور نیچے اسکرول کرنے کے بٹن دکھائیں</string>
<string name="settings_show_shuffle_button">شفل بٹن</string>
<string name="settings_show_shuffle_button_desc">نیچے دائیں نیویگیشن بار میں بے ترتیب اسٹیشن چلانے کا بٹن دکھائیں</string>

[values-uz]
<string name="action_shuffle_play">Tasodifiy stansiyani ijro etish</string>
<string name="radio_browser_unreachable">radio-browser.info hozircha mavjud emas</string>
<string name="settings_show_scroll_buttons">Aylantirish navigatsiya tugmalari</string>
<string name="settings_show_scroll_buttons_desc">Pastki o‘ng navigatsiya panelida tez yuqoriga va pastga aylantirish tugmalarini ko‘rsatish</string>
<string name="settings_show_shuffle_button">Aralashtirish tugmasi</string>
<string name="settings_show_shuffle_button_desc">Pastki o‘ng navigatsiya panelida tasodifiy stansiyani ijro etish tugmasini ko‘rsatish</string>

[values-vi]
<string name="action_shuffle_play">Phát đài ngẫu nhiên</string>
<string name="radio_browser_unreachable">Hiện không thể kết nối tới radio-browser.info</string>
<string name="settings_show_scroll_buttons">Nút điều hướng cuộn</string>
<string name="settings_show_scroll_buttons_desc">Hiển thị nút cuộn nhanh lên trên và xuống dưới ở thanh điều hướng dưới cùng bên phải</string>
<string name="settings_show_shuffle_button">Nút phát ngẫu nhiên</string>
<string name="settings_show_shuffle_button_desc">Hiển thị nút phát đài ngẫu nhiên ở thanh điều hướng dưới cùng bên phải</string>

[values-xh]
<string name="action_shuffle_play">Dlala isitishi esingahleliwe</string>
<string name="radio_browser_unreachable">I-radio-browser.info ayifikeleleki okwangoku</string>
<string name="settings_show_scroll_buttons">Amaqhosha okukhangela okuskrola</string>
<string name="settings_show_scroll_buttons_desc">Bonisa amaqhosha okuskrola ngokukhawuleza phezulu naphantsi kwibar yokukhangela esezantsi ekunene</string>
<string name="settings_show_shuffle_button">Iqhosha lokushova</string>
<string name="settings_show_shuffle_button_desc">Bonisa iqhosha lokudlala isitishi esingahleliwe kwibar yokukhangela esezantsi ekunene</string>

[values-yi]
<string name="action_shuffle_play">שפּילן צופֿעליקע סטאַנציע</string>
<string name="radio_browser_unreachable">radio-browser.info איז איצט נישט דערגרייכלעך</string>
<string name="settings_show_scroll_buttons">מעגילע נאַוויגאַציע קנעפּלעך</string>
<string name="settings_show_scroll_buttons_desc">ווײַזן קנעפּלעך פֿאַר שנעל סקראָלן אַרויף און אַראָפּ אין דער רעכטער אונטערשטער נאַוויגאַציע באַר</string>
<string name="settings_show_shuffle_button">מיש-קנעפּל</string>
<string name="settings_show_shuffle_button_desc">ווײַזן קנעפּל פֿאַר שפּילן אַ צופֿעליקע סטאַנציע אין דער רעכטער אונטערשטער נאַוויגאַציע באַר</string>

[values-yo]
<string name="action_shuffle_play">Mu ibudo àròpọ̀ ṣiṣẹ́</string>
<string name="radio_browser_unreachable">A kò le de radio-browser.info lọ́wọ́lọ́wọ́</string>
<string name="settings_show_scroll_buttons">Àwọn bọtịnụ ìlọ kiri ìyí lọ</string>
<string name="settings_show_scroll_buttons_desc">Fi àwọn bọtịnụ ìyí lọ kíákíá sí òkè àti sí ìsàlẹ̀ hàn ní pẹpẹ ìlọ kiri ìsàlẹ̀ ọ̀tún</string>
<string name="settings_show_shuffle_button">Bọtịnụ àròpọ̀</string>
<string name="settings_show_shuffle_button_desc">Fi bọtịnụ ṣíṣe ibudo àròpọ̀ hàn ní pẹpẹ ìlọ kiri ìsàlẹ̀ ọ̀tún</string>

[values-zh-rCN]
<string name="action_shuffle_play">播放随机电台</string>
<string name="radio_browser_unreachable">目前无法访问 radio-browser.info</string>
<string name="settings_show_scroll_buttons">滚动导航按钮</string>
<string name="settings_show_scroll_buttons_desc">在右下角导航栏中显示快速向上和向下滚动按钮</string>
<string name="settings_show_shuffle_button">随机播放按钮</string>
<string name="settings_show_shuffle_button_desc">在右下角导航栏中显示随机电台播放按钮</string>

[values-zh-rHK]
<string name="action_shuffle_play">播放隨機電台</string>
<string name="radio_browser_unreachable">目前無法連線至 radio-browser.info</string>
<string name="settings_show_scroll_buttons">捲動導覽按鈕</string>
<string name="settings_show_scroll_buttons_desc">在右下角導覽列中顯示快速向上和向下捲動按鈕</string>
<string name="settings_show_shuffle_button">隨機播放按鈕</string>
<string name="settings_show_shuffle_button_desc">在右下角導覽列中顯示隨機電台播放按鈕</string>

[values-zh-rTW]
<string name="action_shuffle_play">播放隨機電台</string>
<string name="radio_browser_unreachable">目前無法連線至 radio-browser.info</string>
<string name="settings_show_scroll_buttons">捲動導覽按鈕</string>
<string name="settings_show_scroll_buttons_desc">在右下角導覽列中顯示快速向上和向下捲動按鈕</string>
<string name="settings_show_shuffle_button">隨機播放按鈕</string>
<string name="settings_show_shuffle_button_desc">在右下角導覽列中顯示隨機電台播放按鈕</string>

[values-zu]
<string name="action_shuffle_play">Dlala isiteshi esingahleliwe</string>
<string name="radio_browser_unreachable">I-radio-browser.info ayitholakali okwamanje</string>
<string name="settings_show_scroll_buttons">Izinkinobho zokuzulazula zokuskrola</string>
<string name="settings_show_scroll_buttons_desc">Bonisa izinkinobho zokuskrola ngokushesha phezulu naphansi kubha yokuzulazula engezansi kwesokudla</string>
<string name="settings_show_shuffle_button">Inkinobho yokushova</string>
<string name="settings_show_shuffle_button_desc">Bonisa inkinobho yokudlala isiteshi esingahleliwe kubha yokuzulazula engezansi kwesokudla</string>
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