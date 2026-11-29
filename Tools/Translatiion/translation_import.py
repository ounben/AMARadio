import os
import re

translations_data = """
[values-af]
<string name="tab_player_cover">Cover</string>
<string name="track_search_group_commercial">Kommersieel / Rekening of intekening</string>
<string name="track_search_group_free">Gratis / Geen aanmelding</string>
<string name="track_search_group_open">Oop / Katalogusdatabasisse</string>
<string name="track_search_web">Websoektog</string>

[values-am]
<string name="tab_player_cover">ሽፋን</string>
<string name="track_search_group_commercial">የንግድ / መለያ ወይም የደንበኝነት ምዝገባ</string>
<string name="track_search_group_free">ነጻ / ያለ መግቢያ</string>
<string name="track_search_group_open">ክፍት / የካታሎግ ዳታቤዞች</string>
<string name="track_search_web">የድር ፍለጋ</string>

[values-ar]
<string name="tab_player_cover">الغلاف</string>
<string name="track_search_group_commercial">تجاري / حساب أو اشتراك</string>
<string name="track_search_group_free">مجاني / بدون تسجيل دخول</string>
<string name="track_search_group_open">مفتوحة / قواعد بيانات الفهرس</string>
<string name="track_search_web">بحث الويب</string>

[values-as]
<string name="tab_player_cover">কভাৰ</string>
<string name="track_search_group_commercial">বাণিজ্যিক / একাউণ্ট বা চাবস্ক্ৰিপচন</string>
<string name="track_search_group_free">বিনামূলীয়া / লগইন অবিহনে</string>
<string name="track_search_group_open">মুক্ত / কেটেলগ ডাটাবেছসমূহ</string>
<string name="track_search_web">ৱেব সন্ধান</string>

[values-az]
<string name="tab_player_cover">Üzlük</string>
<string name="track_search_group_commercial">Kommersiya / Hesab və ya abunəlik</string>
<string name="track_search_group_free">Pulsuz / Girişsiz</string>
<string name="track_search_group_open">Açıq / Kataloq verilənlər bazaları</string>
<string name="track_search_web">Veb axtarışı</string>

[values-be]
<string name="tab_player_cover">Вокладка</string>
<string name="track_search_group_commercial">Камерцыйны / Уліковы запіс або падпіска</string>
<string name="track_search_group_free">Бясплатна / Без уваходу</string>
<string name="track_search_group_open">Адкрытыя / Каталог баз даных</string>
<string name="track_search_web">Вэб-пошук</string>

[values-bg]
<string name="tab_player_cover">Обложка</string>
<string name="track_search_group_commercial">Търговски / Акаунт или абонамент</string>
<string name="track_search_group_free">Безплатно / Без вход</string>
<string name="track_search_group_open">Отворени / Каталожни бази данни</string>
<string name="track_search_web">Уеб търсене</string>

[values-bn]
<string name="tab_player_cover">কভার</string>
<string name="track_search_group_commercial">বাণিজ্যিক / অ্যাকাউন্ট বা সাবস্ক্রিপশন</string>
<string name="track_search_group_free">বিনামূল্যে / লগইন ছাড়া</string>
<string name="track_search_group_open">উন্মুক্ত / ক্যাটালগ ডেটাবেস</string>
<string name="track_search_web">ওয়েব অনুসন্ধান</string>

[values-bs]
<string name="tab_player_cover">Omot</string>
<string name="track_search_group_commercial">Komercijalno / Nalog ili pretplata</string>
<string name="track_search_group_free">Besplatno / Bez prijave</string>
<string name="track_search_group_open">Otvorene / Katalog baze podataka</string>
<string name="track_search_web">Web pretraga</string>

[values-ca]
<string name="tab_player_cover">Portada</string>
<string name="track_search_group_commercial">Comercial / Compte o subscripció</string>
<string name="track_search_group_free">Gratuït / Sense inici de sessió</string>
<string name="track_search_group_open">Obertes / Bases de dades de catàleg</string>
<string name="track_search_web">Cerca web</string>

[values-cs]
<string name="tab_player_cover">Obal</string>
<string name="track_search_group_commercial">Komerční / Účet nebo předplatné</string>
<string name="track_search_group_free">Zdarma / Bez přihlášení</string>
<string name="track_search_group_open">Otevřené / Katalogové databáze</string>
<string name="track_search_web">Vyhledávání na webu</string>

[values-da]
<string name="tab_player_cover">Cover</string>
<string name="track_search_group_commercial">Kommerciel / Konto eller abonnement</string>
<string name="track_search_group_free">Gratis / Intet login</string>
<string name="track_search_group_open">Åbne / Katalogdatabaser</string>
<string name="track_search_web">Websøgning</string>

[values-de]
<string name="tab_player_cover">Cover</string>
<string name="track_search_group_commercial">Kommerziell / Konto oder Abonnement</string>
<string name="track_search_group_free">Kostenlos / Kein Login</string>
<string name="track_search_group_open">Offene / Katalog-Datenbanken</string>
<string name="track_search_web">Websuche</string>

[values-el]
<string name="tab_player_cover">Εξώφυλλο</string>
<string name="track_search_group_commercial">Εμπορική / Λογαριασμός ή συνδρομή</string>
<string name="track_search_group_free">Δωρεάν / Χωρίς σύνδεση</string>
<string name="track_search_group_open">Ανοιχτές / Βάσεις δεδομένων καταλόγου</string>
<string name="track_search_web">Αναζήτηση στο web</string>

[values-es]
<string name="tab_player_cover">Portada</string>
<string name="track_search_group_commercial">Comercial / Cuenta o suscripción</string>
<string name="track_search_group_free">Gratis / Sin iniciar sesión</string>
<string name="track_search_group_open">Abiertas / Bases de datos de catálogo</string>
<string name="track_search_web">Búsqueda web</string>

[values-et]
<string name="tab_player_cover">Kaanepilt</string>
<string name="track_search_group_commercial">Kommerts / Konto või tellimus</string>
<string name="track_search_group_free">Tasuta / Sisselogimiseta</string>
<string name="track_search_group_open">Avatud / Kataloogi andmebaasid</string>
<string name="track_search_web">Veebiotsing</string>

[values-eu]
<string name="tab_player_cover">Azala</string>
<string name="track_search_group_commercial">Merkataritza / Kontua edo harpidetza</string>
<string name="track_search_group_free">Doan / Saioa hasi gabe</string>
<string name="track_search_group_open">Irekiko / Katalogo datu-baseak</string>
<string name="track_search_web">Web-bilaketa</string>

[values-fa]
<string name="tab_player_cover">کاور</string>
<string name="track_search_group_commercial">تجاری / حساب یا اشتراک</string>
<string name="track_search_group_free">رایگان / بدون ورود</string>
<string name="track_search_group_open">باز / پایگاه‌های داده فهرست</string>
<string name="track_search_web">جستجوی وب</string>

[values-fi]
<string name="tab_player_cover">Kansi</string>
<string name="track_search_group_commercial">Kaupallinen / Tili tai tilaus</string>
<string name="track_search_group_free">Ilmainen / Ei kirjautumista</string>
<string name="track_search_group_open">Avoimet / Luettelotietokannat</string>
<string name="track_search_web">Verkkohaku</string>

[values-fil]
<string name="tab_player_cover">Cover</string>
<string name="track_search_group_commercial">Komersyal / Account o subscription</string>
<string name="track_search_group_free">Libre / Walang login</string>
<string name="track_search_group_open">Buksan / Catalog database</string>
<string name="track_search_web">Paghahanap sa web</string>

[values-fr]
<string name="tab_player_cover">Pochette</string>
<string name="track_search_group_commercial">Commercial / Compte ou abonnement</string>
<string name="track_search_group_free">Gratuit / Sans connexion</string>
<string name="track_search_group_open">Ouvertes / Bases de données catalogue</string>
<string name="track_search_web">Recherche web</string>

[values-ga]
<string name="tab_player_cover">Clúdach</string>
<string name="track_search_group_commercial">Tráchtálach / Cuntas nó síntiús</string>
<string name="track_search_group_free">Saor / Gan logáil isteach</string>
<string name="track_search_group_open">Oscailte / Bunachair shonraí catalóige</string>
<string name="track_search_web">Cuardach gréasáin</string>

[values-gl]
<string name="tab_player_cover">Portada</string>
<string name="track_search_group_commercial">Comercial / Conta ou subscrición</string>
<string name="track_search_group_free">Gratuíto / Sen inicio de sesión</string>
<string name="track_search_group_open">Abertas / Bases de datos de catálogo</string>
<string name="track_search_web">Busca web</string>

[values-gu]
<string name="tab_player_cover">કવર</string>
<string name="track_search_group_commercial">વાણિજ્યિક / એકાઉન્ટ અથવા સબ્સ્ક્રિપ્શન</string>
<string name="track_search_group_free">મફત / લૉગિન વગર</string>
<string name="track_search_group_open">ખુલ્લા / કેટલોગ ડેટાબેઝ</string>
<string name="track_search_web">વેબ શોધ</string>

[values-ha]
<string name="tab_player_cover">Murfi</string>
<string name="track_search_group_commercial">Kasuwanci / Asusu ko biyan kuɗi</string>
<string name="track_search_group_free">Kyauta / Babu shiga</string>
<string name="track_search_group_open">Buɗaɗɗu / Bayanan kundin bayanai</string>
<string name="track_search_web">Binciken yanar gizo</string>

[values-he]
<string name="tab_player_cover">עטיפה</string>
<string name="track_search_group_commercial">מסחרי / חשבון או מנוי</string>
<string name="track_search_group_free">חינם / ללא התחברות</string>
<string name="track_search_group_open">פתוחים / מסדי נתונים קטלוגיים</string>
<string name="track_search_web">חיפוש ברשת</string>

[values-hi]
<string name="tab_player_cover">कवर</string>
<string name="track_search_group_commercial">वाणिज्यिक / खाता या सदस्यता</string>
<string name="track_search_group_free">निःशुल्क / लॉगिन के बिना</string>
<string name="track_search_group_open">खुले / कैटलॉग डेटाबेस</string>
<string name="track_search_web">वेब खोज</string>

[values-hr]
<string name="tab_player_cover">Omot</string>
<string name="track_search_group_commercial">Komercijalno / Račun ili pretplata</string>
<string name="track_search_group_free">Besplatno / Bez prijave</string>
<string name="track_search_group_open">Otvorene / Kataloške baze podataka</string>
<string name="track_search_web">Web pretraživanje</string>

[values-hu]
<string name="tab_player_cover">Borító</string>
<string name="track_search_group_commercial">Kereskedelmi / Fiók vagy előfizetés</string>
<string name="track_search_group_free">Ingyenes / Bejelentkezés nélkül</string>
<string name="track_search_group_open">Nyílt / Katalógus-adatbázisok</string>
<string name="track_search_web">Webes keresés</string>

[values-hy]
<string name="tab_player_cover">Շապիկ</string>
<string name="track_search_group_commercial">Առևտրային / Հաշիվ կամ բաժանորդագրություն</string>
<string name="track_search_group_free">Անվճար / Առանց մուտքի</string>
<string name="track_search_group_open">Բաց / Կատալոգի տվյալների բազաներ</string>
<string name="track_search_web">Վեբ որոնում</string>

[values-id]
<string name="tab_player_cover">Sampul</string>
<string name="track_search_group_commercial">Komersial / Akun atau langganan</string>
<string name="track_search_group_free">Gratis / Tanpa login</string>
<string name="track_search_group_open">Terbuka / Basis data katalog</string>
<string name="track_search_web">Pencarian web</string>

[values-ig]
<string name="tab_player_cover">Mkpuchi</string>
<string name="track_search_group_commercial">Azụmahịa / Akaụntụ ma ọ bụ ndenye aha</string>
<string name="track_search_group_free">N\'efu / Enweghị nbanye</string>
<string name="track_search_group_open">Meghere emeghe / Katọlọgụ ọdụ data</string>
<string name="track_search_web">Ọchụchọ webụ</string>

[values-in]
<string name="tab_player_cover">Sampul</string>
<string name="track_search_group_commercial">Komersial / Akun atau langganan</string>
<string name="track_search_group_free">Gratis / Tanpa login</string>
<string name="track_search_group_open">Terbuka / Basis data katalog</string>
<string name="track_search_web">Pencarian web</string>

[values-is]
<string name="tab_player_cover">Umslag</string>
<string name="track_search_group_commercial">Auglýsinga / Reikningur eða áskrift</string>
<string name="track_search_group_free">Ókeypis / Engin innskráning</string>
<string name="track_search_group_open">Opnir / Vörulista gagnagrunnar</string>
<string name="track_search_web">Vefleit</string>

[values-it]
<string name="tab_player_cover">Copertina</string>
<string name="track_search_group_commercial">Commerciale / Account o abbonamento</string>
<string name="track_search_group_free">Gratuito / Nessun accesso</string>
<string name="track_search_group_open">Aperte / Database catalogo</string>
<string name="track_search_web">Ricerca web</string>

[values-iw]
<string name="tab_player_cover">עטיפה</string>
<string name="track_search_group_commercial">מסחרי / חשבון או מנוי</string>
<string name="track_search_group_free">חינם / ללא התחברות</string>
<string name="track_search_group_open">פתוחים / מסדי נתונים קטלוגיים</string>
<string name="track_search_web">חיפוש ברשת</string>

[values-ja]
<string name="tab_player_cover">カバー</string>
<string name="track_search_group_commercial">商用 / アカウントまたはサブスクリプション</string>
<string name="track_search_group_free">無料 / ログイン不要</string>
<string name="track_search_group_open">オープン / カタログデータベース</string>
<string name="track_search_web">ウェブ検索</string>

[values-ji]
<string name="tab_player_cover">דעקל</string>
<string name="track_search_group_commercial">געשעפטלעך / קאָנטע אָדער אַבאָנעמענט</string>
<string name="track_search_group_free">פֿרײַ / אָן לאָגין</string>
<string name="track_search_group_open">אָפֿענע / קאַטאַלאָג דאַטאַבאַסעס</string>
<string name="track_search_web">וועב-זוכן</string>

[values-ka]
<string name="tab_player_cover">ყდა</string>
<string name="track_search_group_commercial">კომერციული / ანგარიში ან გამოწერა</string>
<string name="track_search_group_free">უფასო / შესვლის გარეშე</string>
<string name="track_search_group_open">ღია / კატალოგის მონაცემთა ბაზები</string>
<string name="track_search_web">ვებძიება</string>

[values-kk]
<string name="tab_player_cover">Мұқаба</string>
<string name="track_search_group_commercial">Коммерциялық / Тіркелгі немесе жазылым</string>
<string name="track_search_group_free">Тегін / Кірусіз</string>
<string name="track_search_group_open">Ашық / Каталог дерекқорлары</string>
<string name="track_search_web">Веб-іздеу</string>

[values-km]
<string name="tab_player_cover">គម្រប</string>
<string name="track_search_group_commercial">ពាណិជ្ជកម្ម / គណនី ឬការជាវ</string>
<string name="track_search_group_free">ឥតគិតថ្លៃ / គ្មានការចូល</string>
<string name="track_search_group_open">បើកចំហ / មូលដ្ឋានទិន្នន័យកាតាឡុក</string>
<string name="track_search_web">ស្វែងរកលើបណ្តាញ</string>

[values-kn]
<string name="tab_player_cover">ಕವರ್</string>
<string name="track_search_group_commercial">ವಾಣಿಜ್ಯ / ಖಾತೆ ಅಥವಾ ಚಂದಾದಾರಿಕೆ</string>
<string name="track_search_group_free">ಉಚಿತ / ಲಾಗಿನ್ ಇಲ್ಲದೆ</string>
<string name="track_search_group_open">ತೆರೆದ / ಕ್ಯಾಟಲಾಗ್ ಡೇಟಾಬೇಸ್‌ಗಳು</string>
<string name="track_search_web">ವೆಬ್ ಹುಡುಕಾಟ</string>

[values-ko]
<string name="tab_player_cover">커버</string>
<string name="track_search_group_commercial">상업용 / 계정 또는 구독</string>
<string name="track_search_group_free">무료 / 로그인 불필요</string>
<string name="track_search_group_open">개방형 / 카탈로그 데이터베이스</string>
<string name="track_search_web">웹 검색</string>

[values-ky]
<string name="tab_player_cover">Мукаба</string>
<string name="track_search_group_commercial">Коммерциялык / Аккаунт же жазылуу</string>
<string name="track_search_group_free">Акысыз / Кирүүсүз</string>
<string name="track_search_group_open">Ачык / Каталог маалымат базалары</string>
<string name="track_search_web">Веб издөө</string>

[values-lo]
<string name="tab_player_cover">ປົກ</string>
<string name="track_search_group_commercial">ການຄ້າ / ບັນຊີ ຫຼື ການສະໝັກໃຊ້</string>
<string name="track_search_group_free">ຟຣີ / ບໍ່ຕ້ອງເຂົ້າສູ່ລະບົບ</string>
<string name="track_search_group_open">ເປີດ / ຖານຂໍ້ມູນລາຍການ</string>
<string name="track_search_web">ຄົ້ນຫາເວັບ</string>

[values-lt]
<string name="tab_player_cover">Viršelis</string>
<string name="track_search_group_commercial">Komercinė / Paskyra arba prenumerata</string>
<string name="track_search_group_free">Nemokama / Be prisijungimo</string>
<string name="track_search_group_open">Atviros / Katalogo duomenų bazės</string>
<string name="track_search_web">Paieška internete</string>

[values-lv]
<string name="tab_player_cover">Vāks</string>
<string name="track_search_group_commercial">Komerciāls / Konts vai abonements</string>
<string name="track_search_group_free">Bezmaksas / Bez pieteikšanās</string>
<string name="track_search_group_open">Atvērtas / Kataloga datubāzes</string>
<string name="track_search_web">Tīmekļa meklēšana</string>

[values-mk]
<string name="tab_player_cover">Омот</string>
<string name="track_search_group_commercial">Комерцијално / Сметка или претплата</string>
<string name="track_search_group_free">Бесплатно / Без најава</string>
<string name="track_search_group_open">Отворени / Каталог бази на податоци</string>
<string name="track_search_web">Веб-пребарување</string>

[values-ml]
<string name="tab_player_cover">കവർ</string>
<string name="track_search_group_commercial">വാണിജ്യം / അക്കൗണ്ട് അല്ലെങ്കിൽ സബ്സ്ക്രിപ്ഷൻ</string>
<string name="track_search_group_free">സൗജന്യം / ലോഗിൻ ഇല്ലാതെ</string>
<string name="track_search_group_open">തുറന്ന / കാറ്റലോഗ് ഡാറ്റാബേസുകൾ</string>
<string name="track_search_web">വെബ് തിരയൽ</string>

[values-mn]
<string name="tab_player_cover">Хавтас</string>
<string name="track_search_group_commercial">Арилжааны / Бүртгэл эсвэл захиалга</string>
<string name="track_search_group_free">Үнэгүй / Нэвтрэлтгүй</string>
<string name="track_search_group_open">Нээлттэй / Каталогийн мэдээллийн сан</string>
<string name="track_search_web">Вэб хайлт</string>

[values-mr]
<string name="tab_player_cover">कव्हर</string>
<string name="track_search_group_commercial">व्यावसायिक / खाते किंवा सदस्यता</string>
<string name="track_search_group_free">मोफत / लॉगिनशिवाय</string>
<string name="track_search_group_open">खुले / कॅटलॉग डेटाबेस</string>
<string name="track_search_web">वेब शोध</string>

[values-ms]
<string name="tab_player_cover">Kulit</string>
<string name="track_search_group_commercial">Komersial / Akaun atau langganan</string>
<string name="track_search_group_free">Percuma / Tanpa log masuk</string>
<string name="track_search_group_open">Terbuka / Pangkalan data katalog</string>
<string name="track_search_web">Carian web</string>

[values-mt]
<string name="tab_player_cover">Qoxra</string>
<string name="track_search_group_commercial">Kummerċjali / Kont jew abbonament</string>
<string name="track_search_group_free">B\'xejn / Mingħajr login</string>
<string name="track_search_group_open">Miftuħa / Databases tal-katalgu</string>
<string name="track_search_web">Tfittxija fuq il-web</string>

[values-my]
<string name="tab_player_cover">ကာဗာ</string>
<string name="track_search_group_commercial">စီးပွားဖြစ် / အကောင့် သို့မဟုတ် စာရင်းသွင်းမှု</string>
<string name="track_search_group_free">အခမဲ့ / ဝင်ရောက်ရန်မလို</string>
<string name="track_search_group_open">ဖွင့်လှစ်ထားသော / ကက်တလောက်ဒေတာဘေ့စ်များ</string>
<string name="track_search_web">ဝဘ်ရှာဖွေမှု</string>

[values-nb]
<string name="tab_player_cover">Cover</string>
<string name="track_search_group_commercial">Kommersiell / Konto eller abonnement</string>
<string name="track_search_group_free">Gratis / Ingen pålogging</string>
<string name="track_search_group_open">Åpne / Katalogdatabaser</string>
<string name="track_search_web">Nettsøk</string>

[values-ne]
<string name="tab_player_cover">कभर</string>
<string name="track_search_group_commercial">व्यावसायिक / खाता वा सदस्यता</string>
<string name="track_search_group_free">निःशुल्क / लगइन बिना</string>
<string name="track_search_group_open">खुला / क्याटलग डाटाबेसहरू</string>
<string name="track_search_web">वेब खोज</string>

[values-nl]
<string name="tab_player_cover">Hoes</string>
<string name="track_search_group_commercial">Commercieel / Account of abonnement</string>
<string name="track_search_group_free">Gratis / Geen login</string>
<string name="track_search_group_open">Open / Catalogusdatabases</string>
<string name="track_search_web">Zoeken op internet</string>

[values-nn]
<string name="tab_player_cover">Cover</string>
<string name="track_search_group_commercial">Kommersiell / Konto eller abonnement</string>
<string name="track_search_group_free">Gratis / Inga pålogging</string>
<string name="track_search_group_open">Opne / Katalogdatabasar</string>
<string name="track_search_web">Nettsøk</string>

[values-or]
<string name="tab_player_cover">କଭର୍</string>
<string name="track_search_group_commercial">ବାଣିଜ୍ୟିକ / ଖାତା କିମ୍ବା ସଦସ୍ୟତା</string>
<string name="track_search_group_free">ମାଗଣା / ଲଗଇନ୍ ବିନା</string>
<string name="track_search_group_open">ଖୋଲା / କେଟେଲଗ୍ ଡାଟାବେସ୍</string>
<string name="track_search_web">ୱେବ୍ ସନ୍ଧାନ</string>

[values-pa]
<string name="tab_player_cover">ਕਵਰ</string>
<string name="track_search_group_commercial">ਵਪਾਰਕ / ਖਾਤਾ ਜਾਂ ਗਾਹਕੀ</string>
<string name="track_search_group_free">ਮੁਫ਼ਤ / ਲੌਗਇਨ ਤੋਂ ਬਿਨਾਂ</string>
<string name="track_search_group_open">ਖੁੱਲ੍ਹੇ / ਕੈਟਾਲਾਗ ਡਾਟਾਬੇਸ</string>
<string name="track_search_web">ਵੈੱਬ ਖੋਜ</string>

[values-pl]
<string name="tab_player_cover">Okładka</string>
<string name="track_search_group_commercial">Komercyjne / Konto lub subskrypcja</string>
<string name="track_search_group_free">Bezpłatnie / Bez logowania</string>
<string name="track_search_group_open">Otwarte / Katalog baz danych</string>
<string name="track_search_web">Wyszukiwanie w sieci</string>

[values-ps]
<string name="tab_player_cover">پوښ</string>
<string name="track_search_group_commercial">سوداګریز / حساب یا ګډون</string>
<string name="track_search_group_free">وړیا / بې ننوتلو</string>
<string name="track_search_group_open">خلاص / د کتلاګ ډیټابیسونه</string>
<string name="track_search_web">د ویب لټون</string>

[values-pt]
<string name="tab_player_cover">Capa</string>
<string name="track_search_group_commercial">Comercial / Conta ou subscrição</string>
<string name="track_search_group_free">Gratuito / Sem início de sessão</string>
<string name="track_search_group_open">Abertas / Bases de dados de catálogo</string>
<string name="track_search_web">Pesquisa web</string>

[values-pt-rBR]
<string name="tab_player_cover">Capa</string>
<string name="track_search_group_commercial">Comercial / Conta ou assinatura</string>
<string name="track_search_group_free">Gratuito / Sem login</string>
<string name="track_search_group_open">Abertas / Bases de dados de catálogo</string>
<string name="track_search_web">Pesquisa web</string>

[values-rm]
<string name="tab_player_cover">Cover</string>
<string name="track_search_group_commercial">Cumercial / Conto u abunament</string>
<string name="track_search_group_free">Gratuit / Senza s\'annunziar</string>
<string name="track_search_group_open">Avieutas / Bancas da datas da catalog</string>
<string name="track_search_web">Tschertga en il web</string>

[values-ro]
<string name="tab_player_cover">Copertă</string>
<string name="track_search_group_commercial">Comercial / Cont sau abonament</string>
<string name="track_search_group_free">Gratuit / Fără autentificare</string>
<string name="track_search_group_open">Deschise / Baze de date catalog</string>
<string name="track_search_web">Căutare web</string>

[values-ru]
<string name="tab_player_cover">Обложка</string>
<string name="track_search_group_commercial">Коммерческий / Аккаунт или подписка</string>
<string name="track_search_group_free">Бесплатно / Без входа</string>
<string name="track_search_group_open">Открытые / Каталог баз данных</string>
<string name="track_search_web">Веб-поиск</string>

[values-si]
<string name="tab_player_cover">කවරය</string>
<string name="track_search_group_commercial">වාණිජ / ගිණුම හෝ දායකත්වය</string>
<string name="track_search_group_free">නොමිලේ / පිවිසුමකින් තොරව</string>
<string name="track_search_group_open">විවෘත / නාමාවලි දත්ත සමුදා</string>
<string name="track_search_web">වෙබ් සෙවුම</string>

[values-sk]
<string name="tab_player_cover">Obal</string>
<string name="track_search_group_commercial">Komerčné / Účet alebo predplatné</string>
<string name="track_search_group_free">Zadarmo / Bez prihlásenia</string>
<string name="track_search_group_open">Otvorené / Katalógové databázy</string>
<string name="track_search_web">Vyhľadávanie na webe</string>

[values-sl]
<string name="tab_player_cover">Naslovnica</string>
<string name="track_search_group_commercial">Komercialno / Račun ali naročnina</string>
<string name="track_search_group_free">Brezplačno / Brez prijave</string>
<string name="track_search_group_open">Odprte / Kataloške baze podatkov</string>
<string name="track_search_web">Spletno iskanje</string>

[values-sq]
<string name="tab_player_cover">Kopertina</string>
<string name="track_search_group_commercial">Komerciale / Llogari ose abonim</string>
<string name="track_search_group_free">Falas / Pa hyrje</string>
<string name="track_search_group_open">Të hapura / Bazat e të dhënave të katalogut</string>
<string name="track_search_web">Kërkim në ueb</string>

[values-sr]
<string name="tab_player_cover">Омот</string>
<string name="track_search_group_commercial">Комерцијално / Налог или претплата</string>
<string name="track_search_group_free">Бесплатно / Без пријаве</string>
<string name="track_search_group_open">Отворене / Каталошке базе података</string>
<string name="track_search_web">Веб претрага</string>

[values-sv]
<string name="tab_player_cover">Omslag</string>
<string name="track_search_group_commercial">Kommersiell / Konto eller prenumeration</string>
<string name="track_search_group_free">Gratis / Ingen inloggning</string>
<string name="track_search_group_open">Öppna / Katalogdatabaser</string>
<string name="track_search_web">Webbsökning</string>

[values-sw]
<string name="tab_player_cover">Jalada</string>
<string name="track_search_group_commercial">Kibiashara / Akaunti au usajili</string>
<string name="track_search_group_free">Bure / Bila kuingia</string>
<string name="track_search_group_open">Wazi / Hifadhidata za katalogi</string>
<string name="track_search_web">Utafutaji wa wavuti</string>

[values-ta]
<string name="tab_player_cover">அட்டை</string>
<string name="track_search_group_commercial">வணிகம் / கணக்கு அல்லது சந்தா</string>
<string name="track_search_group_free">இலவசம் / உள்நுழைவு இன்றி</string>
<string name="track_search_group_open">திறந்த / பட்டியல் தரவுத்தளங்கள்</string>
<string name="track_search_web">இணையத் தேடல்</string>

[values-te]
<string name="tab_player_cover">కవర్</string>
<string name="track_search_group_commercial">వాణిజ్య / ఖాతా లేదా సభ్యత్వం</string>
<string name="track_search_group_free">ఉచితం / లాగిన్ లేకుండా</string>
<string name="track_search_group_open">తెరిచిన / కేటలాగ్ డేటాబేస్‌లు</string>
<string name="track_search_web">వెబ్ శోధన</string>

[values-th]
<string name="tab_player_cover">ปก</string>
<string name="track_search_group_commercial">เชิงพาณิชย์ / บัญชีหรือการสมัครสมาชิก</string>
<string name="track_search_group_free">ฟรี / ไม่ต้องเข้าสู่ระบบ</string>
<string name="track_search_group_open">เปิด / ฐานข้อมูลแค็ตตาล็อก</string>
<string name="track_search_web">ค้นหาเว็บ</string>

[values-tr]
<string name="tab_player_cover">Kapak</string>
<string name="track_search_group_commercial">Ticari / Hesap veya abonelik</string>
<string name="track_search_group_free">Ücretsiz / Girişsiz</string>
<string name="track_search_group_open">Açık / Katalog veritabanları</string>
<string name="track_search_web">Web araması</string>

[values-uk]
<string name="tab_player_cover">Обкладинка</string>
<string name="track_search_group_commercial">Комерційний / Обліковий запис або підписка</string>
<string name="track_search_group_free">Безкоштовно / Без входу</string>
<string name="track_search_group_open">Відкриті / Каталог баз даних</string>
<string name="track_search_web">Вебпошук</string>

[values-ur]
<string name="tab_player_cover">کور</string>
<string name="track_search_group_commercial">تجارتی / اکاؤنٹ یا سبسکرپشن</string>
<string name="track_search_group_free">مفت / لاگ ان کے بغیر</string>
<string name="track_search_group_open">کھلے / کیٹلاگ ڈیٹا بیسز</string>
<string name="track_search_web">ویب تلاش</string>

[values-uz]
<string name="tab_player_cover">Muqova</string>
<string name="track_search_group_commercial">Tijoriy / Hisob yoki obuna</string>
<string name="track_search_group_free">Bepul / Kirishsiz</string>
<string name="track_search_group_open">Ochiq / Katalog ma\'lumotlar bazalari</string>
<string name="track_search_web">Veb-qidiruv</string>

[values-vi]
<string name="tab_player_cover">Bìa</string>
<string name="track_search_group_commercial">Thương mại / Tài khoản hoặc đăng ký</string>
<string name="track_search_group_free">Miễn phí / Không cần đăng nhập</string>
<string name="track_search_group_open">Mở / Cơ sở dữ liệu danh mục</string>
<string name="track_search_web">Tìm kiếm web</string>

[values-xh]
<string name="tab_player_cover">Ikhava</string>
<string name="track_search_group_commercial">Ezorhwebo / I-akhawunti okanye umrhumo</string>
<string name="track_search_group_free">Simahla / Akukho kungena</string>
<string name="track_search_group_open">Vulekileyo / Iikhathalogu zogcino-lwazi</string>
<string name="track_search_web">Uphendlo lwewebhu</string>

[values-yi]
<string name="tab_player_cover">דעקל</string>
<string name="track_search_group_commercial">געשעפטלעך / קאָנטע אָדער אַבאָנעמענט</string>
<string name="track_search_group_free">פֿרײַ / אָן לאָגין</string>
<string name="track_search_group_open">אָפֿענע / קאַטאַלאָג דאַטאַבאַסעס</string>
<string name="track_search_web">וועב-זוכן</string>

[values-yo]
<string name="tab_player_cover">Ideri</string>
<string name="track_search_group_commercial">Iṣowo / Àkọọlẹ tàbí ìforúkọsílẹ̀</string>
<string name="track_search_group_free">Ọ̀fẹ́ / Láìsí iwọlé</string>
<string name="track_search_group_open">Ṣíṣí / Àwọn ibi ìpamọ́ dátà àkójọ</string>
<string name="track_search_web">Ìwádìí wẹ́ẹ̀bù</string>

[values-zh-rCN]
<string name="tab_player_cover">封面</string>
<string name="track_search_group_commercial">商业 / 账户或订阅</string>
<string name="track_search_group_free">免费 / 无需登录</string>
<string name="track_search_group_open">开放 / 目录数据库</string>
<string name="track_search_web">网页搜索</string>

[values-zh-rHK]
<string name="tab_player_cover">封面</string>
<string name="track_search_group_commercial">商業 / 帳戶或訂閱</string>
<string name="track_search_group_free">免費 / 無需登入</string>
<string name="track_search_group_open">開放 / 目錄資料庫</string>
<string name="track_search_web">網頁搜尋</string>

[values-zh-rTW]
<string name="tab_player_cover">封面</string>
<string name="track_search_group_commercial">商業 / 帳戶或訂閱</string>
<string name="track_search_group_free">免費 / 無需登入</string>
<string name="track_search_group_open">開放 / 目錄資料庫</string>
<string name="track_search_web">網頁搜尋</string>

[values-zu]
<string name="tab_player_cover">Ikhava</string>
<string name="track_search_group_commercial">Ezohwebo / I-akhawunti noma ukubhalisa</string>
<string name="track_search_group_free">Mahhala / Ngaphandle kokungena</string>
<string name="track_search_group_open">Vulekile / Izizinda zedatha zekhathalogi</string>
<string name="track_search_web">Usesho lwewebhu</string>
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