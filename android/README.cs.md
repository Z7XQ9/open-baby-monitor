# Open Baby Monitor – Android 0.0.78

[English](README.md) | **Čeština** | [Úvod projektu](../README.cs.md)

Prototyp uživatelského rozhraní a testu HTTPS. Párování přes server je implementováno; živý přenos, vzájemné ověření telefonů ani přístup ke kameře a mikrofonu zatím nejsou implementovány. Nepoužívejte jej k hlídání dítěte.

## Rozhraní 0.0.78

V nastavení aplikace lze zvolit jazyk telefonu, češtinu nebo angličtinu. Úvodní obrazovka je uprostřed tří vodorovně posuvných stránek: vlevo rodičovská a vpravo dětská jednotka. Tlačítka režimů přecházejí na příslušnou stránku animací. Tři nadpisy se při posouvání pohybují a aktivní nadpis se zvětšuje uprostřed; lze na ně i klepnout. Jediné ozubené kolo zůstává vpravo dole na všech třech stránkách a další čtyři ikony se vedle něj vysouvají při přechodu do režimu jednotky. Ozubené kolo otevírá nastavení přenosu (v režimech jednotek), jazyka a serveru. Tah začínejte kousek uvnitř displeje kvůli systémovému gestu Zpět. Mediální ovládání je neaktivní a plánované volby jsou označené. Ikony jsou dočasné vektorové podklady. Čeká na test na telefonu.

Tlačítko dětské jednotky je na úvodní stránce i v dětském režimu. Červená znamená vypnutou ukázku nebo simulovanou chybu, zelená s pulzující tečkou aktivní ukázku. Akční text a označení ukázky bez živého hlídání jsou uvnitř tlačítka. Vypnutí vyžaduje potvrzení Ano/Ne. V nastavení aplikace je dočasná volba simulace chyby sítě, serveru, HTTPS, oprávnění kamery a mikrofonu nebo výpadku spojení. Klepnutí na červené chybové tlačítko rozbalí detail směrem nahoru. Simulace chyby ukončí ukázku; zrušení chyby ji automaticky nespustí. Skutečná automatická detekce chyb ani oprávnění kamery a mikrofonu zatím nejsou implementovány.

Dětská jednotka má v liště nad náhledem dvě ovládací ikony pro simulaci přepnutí kamery (s potvrzením Ano/Ne) a baterky. Ovládání respektuje funkce deklarované zařízením, nikoli skutečnou funkčnost hardwaru. Baterka je v ukázce dostupná při zvolené zadní kameře a deklarovaném blesku nezávisle na stavu ukázky hlídání; při přepnutí kamery, vypnutí nebo simulované chybě se vynuluje. Kamera ani blesk se skutečně nezapínají.

Stav výchozí sítě telefonu se čte z Androidu. Červená přeškrtnutá anténa značí chybějící síť; neutrální anténa dostupnou síť bez potvrzeného živého přenosu. Dialog nabízí dvě tlačítka pro systémové nastavení Wi-Fi a sítě místo plovoucího panelu Internet a upozorňuje na účtované připojení. Při volbě mobilních dat kontroluje stav všech aktivních logických slotů SIM bez žádosti o oprávnění ke stavu telefonu; při absenci všech SIM zobrazí upozornění na SIM/eSIM, u nepodporovaného hardwaru doporučí Wi-Fi a při neznámém stavu umožní otevřít nastavení. Pod kamerou dětské jednotky jsou výslovně označené ukázkové rodičovské jednotky s informací o stavu a lokálními přepínači přístupu. Nejde o skutečné párování ani autorizaci.

Údaj o baterii je skrytý v dětské jednotce; v rodičovské zůstává zástupný údaj o vzdálené baterii. Tlačítko ukázky spuštění a vypnutí nejprve uvádí aktuální stav a poté akci.

Potvrzení přepnutí kamery lze vypnout zaškrtnutím Příště nezobrazovat a potvrzením přepnutí; znovu zapnout v sekci Zobrazení a ovládání. Ukazatel hlasitosti lze umístit mimo obraz (výchozí) nebo do průhledného zaobleného pouzdra ve spodní části obrazu. Obě volby se ukládají lokálně; ukazatel zatím neobsahuje skutečný zvukový signál.

Dětská jednotka má seznam až čtyř viditelných ukázkových jednotek s vnitřním posouváním. V nastavení lze ukázky přidat, přesouvat a mazat; pořadí a přepínače se ukládají lokálně. Test hlasitosti pouze simuluje signál a barevný přechod zelená–žlutá–červená. Bez nastaveného HTTPS serveru se zobrazí rozbalovací upozornění a odkaz na nastavení. Přímý místní režim bez serveru, QR pozvánky, jednorázové ověřovací kódy a skutečná autorizace jsou plánované.

Správa jednotek používá samostatné rámečky s ovládáním pořadí, typem pozvánky a zaznamenaným datem přidání (starší ukázky mají datum neznámé). Ukázka zvuku dětské jednotky nyní zobrazuje 19 frekvenčních pásem s testovacími posuvníky basů, středů a výšek; skutečná FFT analýza zatím není implementována.

Ukázkové jednotky lze přejmenovat klepnutím na jméno; názvy se ukládají a celkový počet je vždy viditelný. Spektrum je vždy v náhledu. Dětská jednotka na šířku má kameru vlevo, posuvný seznam vpravo podle dostupné výšky, síťovou ikonu bez popisku a dole návrat na hlavní stránku i nastavení. Při otočení aktivita zůstává zachována; přechod rotace zajišťuje Android. Ostatní obrazovky mají původní rozložení.

Dětská jednotka na šířku má širší adaptivní náhled u levého bezpečného okraje, nad ním vycentrovaný nadpis dětské jednotky a dole klikací nadpis Chůvička. Satelit, přepnutí kamery a baterka jsou ve svislém průhledném panelu vlevo v náhledu; spektrum má rovněž průhledné pozadí. Náhled zabírá přibližně 61–66 % střední šířky a budoucí video se zobrazí bez deformace. Z dětské jednotky se lze vrátit jen tažením dolů. Seznam je výškově zarovnaný s náhledem a tlačítko režimu je pouze pod seznamem. Svislá lišta vpravo zůstává. Navigace na šířku je svislá: tažením dolů z dětské jednotky se přejde na hlavní stránku. Na výšku zůstává vodorovná. Rotaci zajišťuje Android.

Dětská jednotka již nezobrazuje satelit místní sítě nad náhledem ani v něm. Satelity rodičovských jednotek a rodičovská obrazovka zůstávají beze změny. Síťové problémy se zobrazují v červeném tlačítku režimu s odkazem na systémové nastavení připojení. Před spuštěním ukázky na mobilních datech nebo potenciálně účtované síti se zobrazí potvrzení s možností příště nezobrazovat; upozornění lze obnovit v nastavení aplikace. Kontrola používá stav sítě Androidu, nikoliv test serveru. Skutečný přenos zatím neprobíhá.

Dětská jednotka na výšku má ikony přepnutí kamery a baterky v pravém horním rohu náhledu na průhledném pozadí. Samostatný řádek ikon je odstraněn a náhled začíná blíže nadpisu. Rozložení na šířku a rodičovská jednotka zůstávají beze změny.

Dětská jednotka nabízí náhled na celou obrazovku z levého horního rohu v obou orientacích. Systémové lišty se dočasně skryjí; ovládání kamery, spektrum a tlačítko režimu mají průhledné pozadí, seznam jednotek je výchozím stavem sbalený a po rozbalení vycentrovaný. Ukončení ikonou vlevo nahoře nebo tlačítkem Zpět zachová stav ukázky. Jde o grafický prototyp, nikoliv živý obraz kamery.

V celoobrazovkovém režimu se varování a vycentrovaný seznam jednotek zvětšují podle obsahu až po dostupnou výšku displeje; posouvání je nutné pouze tehdy, když se obsah nevejde. Otevření jednoho panelu zavře druhý. Počet jednotek a tlačítko režimu zůstávají mimo posuvný obsah. Běžné rozložení si ponechává původní omezení.

Prostřední stránka má přirozenější popisy režimů. Na šířku jsou dětská chůvička a rodičovská jednotka vedle sebe, nahoře je navigační nadpis dětské jednotky a dole rodičovské. Tlačítko režimu a nastavení zůstávají dostupné. Samostatné obrazovky jednotek se nemění.

Gesta na hlavní stránce na šířku mají přímo určený směr pohybu prstu: nahoru otevře dětskou chůvičku, dolů rodičovskou jednotku. Výchozí gesto pageru je na hlavní a dětské stránce vypnuté, aby nekolidovalo. Nadpis dětské stránky odpovídá názvu režimu.

Hlavní stránka na šířku má jediný rozpoznávač směru pohybu prstu před vnitřním posouváním. Dotykové posouvání svislého pageru je vypnuté na všech stránkách, na výšku je beze změny. Z hlavní stránky nahoru na dětskou chůvičku, dolů na rodičovskou jednotku; z dětské dolů zpět. Z rodičovské lze zpět tahem nahoru mimo spotřebované posouvání nebo tlačítkem ukončení.

Rodičovská jednotka má vlastní celoobrazovkový režim, procenta baterie chůvičky, satelit se čtyřmi čárkami síly signálu a dialog s detailem připojení. Údaje místního telefonu nenahrazují údaje chůvičky. Výchozí stav je neznámý; v dialogu lze vybrat jasně označené nepersistentní ukázky Wi-Fi a mobilních dat. Živý přenos ani vzdálená telemetrie zatím nejsou implementovány. Dětská a hlavní obrazovka ani gesta se nemění.

Signál chůvičky má vlastní popisek a je zarovnaný doleva s náhledem. Na výšku náhled využívá zbývající výšku místo pevného poměru 4:3; stav, upozornění prototypu a ovládání ukončení zůstávají viditelné. Velikost náhledu na šířku se nemění.

Signál rodičovské jednotky zobrazuje pouze čárky bez satelitu, s klikací plochou bez ořezu textu. V obou režimech náhledu je ukázka vzdáleného ovládání baterky. V detailu připojení lze zvolit ukázkové připojení a přední kameru a vyzkoušet potvrzení včetně trvalého vypnutí upozornění. Skutečný příkaz se neodesílá; bez údajů tlačítko otevře detail. Reálné ovládání a ověření dostupnosti baterky zatím nejsou implementovány.

Rodičovská jednotka zobrazuje dostupnost nastaveného serveru ověřenou HTTPS testem (nikoliv živé spojení); při zobrazení rodičovské stránky se kontrola opakuje 30 sekund po dokončení předchozího testu. Kliknutí na Server otevře stávající HTTPS nastavení pro změnu adresy. Stav napájení chůvičky je výchozím stavem neznámý, v označených ukázkách simulovaný. Vyhledávání serverů v síti ani živá telemetrie zatím nejsou implementovány.

Rodičovská jednotka na šířku má široký náhled s pružnou výškou přes dostupnou šířku displeje. Ukončení sledování, spektrum a spodní ovládání jsou uvnitř obrazu; ukončení vrátí na prostřední stránku. Tlačítko je i v celoobrazovkovém režimu na šířku. Rozložení na výšku, dětská a hlavní stránka se nemění. Živé video ani hlídání zatím nejsou implementovány.

Rodičovská jednotka na šířku má svislé ovládání vlevo; signál, server, baterie, baterka, ukončení a zvukové spektrum jsou uvnitř náhledu. Mimo náhled zůstává pouze kompaktní nadpis běžné stránky. Duplicitní adresa serveru pod obrazem se na šířku nezobrazuje; nastavení je stále dostupné přes ukazatel serveru. Upozornění prototypu je uvnitř obrazu. Celoobrazovkový režim na šířku používá stejné rozložení; režim na výšku ani ostatní stránky se nemění.

V obou režimech rodičovské jednotky na šířku je ovládací lišta vpravo. Levý sloupec uvnitř obrazu obsahuje fullscreen, baterku, signál, server, procenta baterie a stav napájení. Signál a baterie otevřou detail, server otevře nastavení serveru. Střed zůstává volný kromě stávajícího spodního ukončení, spektra a upozornění prototypu. Režim na výšku a ostatní stránky se nemění.

Rodičovská jednotka na šířku má zúžený informační sloupec 84 dp s čárkami signálu, obrysovou ikonou baterie a procenty, serverem a napájením pod sebou. Nadpis je uvnitř obrazu, náhled využívá celou dostupnou stránku; v celoobrazovkovém režimu se bezpečné okraje vztahují na ovládání, nikoliv na obraz. Běžný režim ponechává systémové lišty. Režim na výšku a ostatní stránky se nemění.

Pouze v celoobrazovkovém režimu rodičovské jednotky na výšku je baterka přesunuta do spodní lišty mezi zvonek a nastavení. Tlačítko fullscreen zůstává vlevo nahoře a stavové údaje využijí místo po baterce. Stav ukázky baterky a potvrzovací dialog se nemění. Ostatní rozložení se nemění.

Nastavení serveru automaticky provede časově omezené vyhledávání DNS-SD v místní síti. Nalezenou IPv4 HTTPS adresu lze vybrat a poté použít stávající uložení, ověření certifikátu a test dostupnosti. Vyhledávání samo nemění důvěru ani neposílá požadavky na nalezené servery. Server musí oznamovat _obm._tcp přes Avahi (viz dokumentace serveru). QR nastavení a párování zatím nejsou implementovány.

V globálním nastavení je první párování se serverem 0.0.2. Chůvičku zaregistruj kódem ze serveru, vytvoř jednorázovou pozvánku pro rodiče, použij ji na rodičovském telefonu a ověř oba přístupy. Tokeny jsou v soukromém nastavení aplikace vázané na adresu a důvěru serveru. Změna kterékoliv hodnoty odstraní místní přístupy. QR, individuální odvolávání a média zatím nejsou implementovány.

Dětská obrazovka nyní zobrazuje skutečný seznam oprávněných rodičů ze serveru 0.0.3 a při zobrazení jej obnovuje každých pět sekund. Tlačítko Přidat rodičovskou jednotku vytváří jednorázovou pozvánku a umožňuje sdílení systémovým dialogem Androidu. Registrace a zadání kódu zůstávají v nastavení. Seznam neprokazuje živé připojení. QR a média zatím nejsou hotové.

Přepínače v seznamu rodičů nyní skutečně vypínají a obnovují individuální oprávnění bez nového párování (server 0.0.4). Šedý signál značí neznámý živý stav, červený přeškrtnutý vypnutý přístup. Média zatím nejsou hotová.

Se serverem 0.0.5 je skutečný seznam rodičů také v globálním nastavení registrované chůvičky. Kliknutím na jméno lze přejmenovat, přepínačem dočasně vypnout a odebráním trvale zneplatnit přístup. Rodič se odhlásí v nastavení párování, čímž odvolá vlastní token i při vypnutém přístupu. Stávající párování zůstávají platná. Živý stav a média nejsou implementovány.

Android 0.0.78 vytváří trvalou podpisovou identitu P-256 pro instalaci aplikace v Android Keystore. Nastavení zobrazuje otisk veřejného klíče SHA-256, místní test podpisu a dostupné informace o hardwarové ochraně. Zatím bez změny serveru, registrace klíče v síti a vzájemného ověření. Viz [bezpečnostní architektura](../docs/security-architecture.md).

Android 0.0.78 přidává místní očekávané otisky protějšků do globálního nastavení spárovaných zařízení. Porovnej celý SHA-256 otisk přímo na druhém telefonu, přidej místní jméno a potvrď. Chůvička může uložit více rodičů, rodič jednu chůvičku. Otisky jsou vázané na aktuální přístup a vlastní klíč a mažou se při resetu párování. Server je nedodává; výměna podpisů ani autorizace médií je zatím nepoužívají. Odebrání otisku neodvolává přístup na serveru. Nejde o dokončené ověření protějšku.

Android 0.0.78 přidává výslovný test podpisů dvou telefonů se serverem 0.0.6. Oba spustí test v nastavení očekávané identity. Podpisy ECDSA zahrnují čerstvé náhodné výzvy, roli a oba očekávané otisky. Výsledky se neukládají ani nepovolují média; sjednání klíčů zatím není hotové. Viz [bezpečnostní architektura](../docs/security-architecture.md).

Android 0.0.78 přidává výslovný test přímého vzájemně autentizovaného TLS 1.3 v LAN (Android 10+). Spusť test na chůvičce, zadej zobrazenou soukromou IPv4 adresu na rodičovském telefonu a spusť jeho test. Oba otisky SPKI musí odpovídat nezávisle uloženým otiskům; přenáší se jen 32 náhodných bajtů s jejich vrácením. Bez změny serveru, bez slabšího TLS, kamery a mikrofonu. Nejde o produkční mediální kanál ani vynucení přístupu. VPN nebo izolace Wi-Fi může test znemožnit.

Android 0.0.78 zpřesňuje diagnostiku přímého TLS: zobrazuje roli, chybějící přístup nebo otisk a rozlišuje chyby připojení, navázání TLS a výměny dat. Nadále vyžaduje vzájemně ověřené TLS 1.3 bez slabší náhrady. Bez změny serveru.

Android 0.0.78 testuje podpis ECDSA předem vypočteného SHA-256 otisku, který potřebuje TLS Androidu. Staré klíče lze výslovně nahradit novým aliasem povolujícím SHA-256 a NONE. Otisk se změní, proto je nutné znovu uložit nové otisky na obou telefonech. Párování na serveru zůstává. Bez automatické výměny nebo slabšího TLS. Diagnostika zobrazí řetězec typů výjimek a místní kódy chyb certifikátu.

Android 0.0.78 přidává omezený test vzájemně ověřeného TLS 1.3 přes server 0.0.7. Spusť na obou telefonech během 90 sekund. Bez IP adresy protějšku. Vnitřní TLS zpracovává Android JSSE SSLEngine; bez médií a bez vynucení oprávnění k přenosu na koncích. Bez nových závislostí.

Android 0.0.78 přidává negativní testy TLS na rodičovské jednotce. Na chůvičce spusť běžný test přes server, na rodiči vyber chybný očekávaný otisk nebo pozměněný šifrovaný záznam. Směrování zůstává stejné; test dat mění jeden bajt úplného šifrovaného záznamu po autentizaci. Úspěch vyžaduje místní odmítnutí TLS v příslušné kontrole, nikoli vypršení času či nesouvisející chybu. Po obou negativních testech zopakuj běžný test. Bez změny uložených otisků a serveru.

Android 0.0.78 přidává samostatné místní oprávnění chůvičky pro každý nezávisle uložený otisk. Staré i nové otisky jsou výchozím stavem zakázané až do výslovného povolení. Přenos přes server kontroluje místní stav před požadavky, při ověření certifikátu a před výměnou dat a dokončením testu; přímý TLS test chůvičky jej také kontroluje. Negativní test: ponechte serverový přístup povolený, vypněte místní oprávnění, spusťte místní odmítnutí na chůvičce a běžný test přes server na rodiči. Úspěch znamená odmítnutí v místní kontrole certifikátu. Pak místní oprávnění povolte a zopakujte běžný test. Identity a párování zůstávají. Bez změny serveru. Zatím diagnostika, nikoli produkční autorizace médií.

Android 0.0.78 umožňuje v detailu satelitu ručně propojit položku serveru s nezávisle ověřeným místním otiskem. Po přiřazení je přístup zakázaný; přepínač propojené položky nejprve mění místní oprávnění a potom žádá server o změnu. Propojené položky zůstávají viditelné i bez serveru, s místním jménem a oprávněním. Nepropojené položky jsou označeny jako pouze serverové. Odebrání propojené jednotky nejprve odstraní místní otisk; odvolání všech přístupů nejprve vymaže místní otisky. Bez automatické důvěry v ID serveru. Staré nepřiřazené otisky zachovávají diagnostická oprávnění; produkční párování a média zatím nejsou hotové. Bez změny serveru.

Android 0.0.78 přidává výslovný test 15 sekund mono PCM zvuku přes přímé vzájemně ověřené TLS 1.3 v soukromé Wi-Fi (TCP 38444, Android 10+), pouze v popředí. Chůvička vyžaduje přiřazený a místně povolený otisk a oprávnění mikrofonu, rodič uložený otisk chůvičky. Spusť nejprve chůvičku, na rodiči zadej její IP. Obě obrazovky musí zůstat otevřené. Bez změny serveru, ukládání na disk, kamery, hlídání na pozadí a nešifrované náhrady. Kontrola uzavírá spojení při zrušení, ztrátě oprávnění nebo místním odvolání. Nejde o produkční chůvičku. Testujte pouze s necitlivým zvukem.

Android 0.0.78 zobrazuje důvod nepřipravenosti každého místního otisku pro zvuk a umožňuje přiřazení a povolení přímo v testu zvuku. Uživatel vybere existující položku serveru a potvrdí nezávisle ověřený otisk. Nejprve se uloží místní oprávnění a potom se požádá server o synchronizaci. Bez automatického přiřazení nebo oslabení TLS a místních oprávnění. Bez změny serveru.

Android 0.0.78 a server 0.0.8 přidávají pětisekundový test zvuku přes server pouze v popředí. Na obou telefonech spusť nové tlačítko zvuku přes server. Bez IP protějšku; samostatný relay a přesná dohoda o verzi uvnitř TLS. Povinné místní oprávnění otisku a vzájemné TLS 1.3. Server předává neprůhledné TLS záznamy, neukládá soubory se zvukem a má omezené fronty. Přímý zvuk zůstává. Zatím bez produkčního hlídání, služby na pozadí a záruky latence.

Android 0.0.78 prodlužuje zvuk přes server na 30 sekund, s šifrovaným protokolem V2 a ověřeným potvrzením každých 500 ms zvuku. Rodič sleduje skutečně dešifrovaná data, chůvička ověřená potvrzení. Tři sekundy bez postupu ukončí test, zobrazí varování a rodič zkusí přehrát varovný tón v popředí. Bez automatického obnovení; úmyslné místní ukončení nevyvolá místní alarm. Server 0.0.9 zvyšuje omezený objem na 2 MiB na odesílatele; Caddy beze změny. Aktualizuj oba telefony. Přímý 15sekundový test se nemění. Zatím nepoužívej k hlídání.

Android 0.0.78 přidává omezené automatické obnovování zvuku přes server po přerušení ověřeného spojení. Každý pokus vyžaduje novou relaci, nonce, TLS kontext a ověření protějšku. Varování zmizí až při příchodu skutečných ověřených dat nebo potvrzení; bez náhrady při chybě TLS či odmítnutí oprávnění. Nejvýše osm pokusů, 90 sekund na obnovu a 180 sekund na celý experiment, s omezeným doběhem síťových požadavků. Obnovená relace spustí nový třicetisekundový test, nikoli přehrání starého zvuku. Ruční místní ukončení, odchod z obrazovky a ztráta místního oprávnění obnovu ukončí. Server 0.0.9 a Caddy beze změny. Nejde o produkční hlídání.

Android 0.0.78 prodlužuje test zvuku přes server v popředí na 60 sekund. Aktualizuj oba telefony: šifrovaný aplikační protokol V3 přidává typ dávky a ověřené ukončení s potvrzením. Kterýkoli telefon může při fungujícím přenosu požádat o ukončení; protějšek po úspěšné výměně skončí bez obnovování. Odesílatel posledního potvrzení nemůže prokázat jeho doručení; selhání nebo časový limit jsou označeny jako místní nepotvrzené ukončení. Při výpadku může protějšek varovat nebo obnovovat. Obnova zůstává omezená (8 pokusů, 90 sekund na obnovu, celkem 240 sekund). Server 0.0.9 a Caddy beze změny, zachovány limity 2 MiB a 120 sekund. Přímý zvuk beze změny. Bez hlídání na pozadí.

Android 0.0.78 / server 0.0.12 nahrazují minutový test nepřetržitým zvukem V4 v popředí na samostatné cestě API. Při funkčním spojení není celkový limit dat ani času. Po navázání ověřeného spojení se obnova při chybě přenosu opakuje s omezenou prodlevou až do ukončení, ztráty místního oprávnění nebo konečné bezpečnostní či protokolové chyby. Rodič opakuje varovné tóny při výpadku. Povinné vzájemné TLS, místní oprávnění a ověřené ukončení. První připojení má stále limit 40 sekund. Přímý test beze změny. Aktualizuj oba telefony a server. Bez služby na pozadí, obrazu, produkčního hlídání a záruky dostupnosti.

Android 0.0.78 přesouvá nepřetržitý zvuk přes server, kontrolu výpadku a varovné tóny do neveřejné služby spuštěné uživatelem (mikrofon na chůvičce, přehrávání na rodiči). Povol oznámení a oba kanály. Spusť z viditelného nastavení a poté zamkni telefon nebo přepni aplikaci. Ukončení je v trvalém oznámení a v nastavení. Částečný wake lock platí pouze za běhu služby; bez automatického restartu či spuštění po startu telefonu. Konečná chyba rodiče zobrazí samostatné varování. Přímý test Wi-Fi zůstává pouze v popředí. Server 0.0.12 beze změny. Zamknutí, Doze, omezení výrobce a ukončení procesu vyžadují test. Režim jen při hluku a webová oznámení zatím nejsou hotové.

Android 0.0.78 přidává v nastavení rodiče režim pouze upozornění s místním nastavitelným RMS prahem (-55 až -15 dBFS, výchozí -35). Rodič dál přijímá a ověřuje zvuk, ale ztlumí přehrávání. Pět po sobě jdoucích dávek po 100 ms nad prahem vyvolá samostatné oznámení; sekunda pod prahem sníženým o 4 dB znovu aktivuje detekci, s odstupem alespoň 15 sekund. Alarm výpadku je nezávislý. Bez změny serveru a protokolu, bez ukládání zvuku nebo klasifikace pláče. Systém může oznámení potlačit. Testuj necitlivý zvuk, zamknutí i výpadek. Zatím nepoužívej k hlídání dítěte.

Android 0.0.78 automaticky zapíná poslech při pěti hlasitých dávkách a ponechá jej zapnutý deset sekund od poslední dávky nad hranicí hystereze. Časový odstup oznámení poslech neblokuje. Vypnutím volby se vrátí nepřetržitý poslech. Při obnově spojení či změně citlivosti se detekce resetuje. Bez změny serveru, protokolu nebo TLS. Prvních přibližně 400 ms události může být ztlumených; bez ukládání předchozího zvuku. Samostatný test detektoru lze spustit v adresáři android příkazem `kotlinc app/src/main/java/io/github/z7xq9/openbabymonitor/NoiseDetector.kt tests/NoiseDetectorTest.kt -include-runtime -d noise-test.jar` a poté `java -jar noise-test.jar` (vytvořený jar neukládejte do repozitáře).

Android 0.0.78 přidává samostatný test kamery v popředí přes místní Wi-Fi (Android 10+, TCP 38448). Ukonči zvukovou službu, povol kameru chůvičky, spusť test na chůvičce a na rodiči zadej zobrazenou IPv4 adresu. Pět omezených JPEG snímků zadní kamery vznikne až po vzájemně ověřeném TLS 1.3 a dohodě režimu; rodič je potvrdí a zobrazí. Bez ukládání na disk, serveru, zvuku, plynulého videa a kamery na pozadí. Místní oprávnění médií je povinné. Odchod z nastavení nebo změna oprávnění test zruší. Použij necitlivou testovací scénu. Chování kamery a úklid zdrojů vyžadují test na telefonech. Bez změny serveru.

Android 0.0.78 přidává diagnostiku fáze selhání kamery a kódy chyb Camera2. Stav popředí se předává atomicky z hlavního vlákna. Test hledá první zadní kameru s podporovanou omezenou JPEG konfigurací a povoluje nejvýše 1920x1080 bodů (2 073 600 celkem) a 2 MiB na snímek. TLS, oprávnění a limit pěti snímků zůstávají. Bez aktualizace serveru. Při chybě pošli diagnostické kódy z obou telefonů.

Android 0.0.78 / server 0.0.12 přidávají oddělený test pěti snímků přes server. Po ukončení zvuku spusť na obou telefonech tlačítko obrazu přes server během 45 sekund. Bez IP protějšku. Používá ověřený výběr kamery a omezenou validaci JPEG; snímání až po novém vzájemně ověřeném TLS 1.3 a dohodě režimu. Ověřená potvrzení po 4 KiB omezují rozpracovaná data. Bez záznamu aplikací, plynulého videa nebo kamery na pozadí. Přímý obraz a zvuk beze změny. Vyžaduje test na telefonech.

Android 0.0.78 přidává samostatný experimentální živý JPEG náhled až 40 snímků přes stávající obrazový relay. Na obou telefonech zvol stejný režim; šifrovaná značka náhledu se liší od testu pěti snímků, bez přechodu na starší režim. Rodič zobrazuje skutečně naměřenou průměrnou rychlost příjmu FPS, nikoli udávanou frekvenci kamery. Ověřený výběr zadní kamery, kvalita JPEG 55, nejvýše 256 KiB na snímek a prodleva 100 ms mezi snímky. Části 4 KiB s ověřeným potvrzením po okně 16 KiB a celém snímku. Limity serveru 12 MiB a 120 sekund zůstávají; příliš velký snímek test ukončí. Bez aktualizace serveru, nepřetržitého videa, souběžného zvuku a kamery na pozadí. Testuj pouze necitlivou scénu.

Android 0.0.78 zkouší JPEG náhled V2 s vnějším HTTPS kontextem důvěry pro celou relaci (umožňuje opakované využití spojení), aplikačními bloky 16 KiB, ověřeným potvrzením po 32 KiB nebo konci snímku, prodlevou prázdného dotazu 10 ms, kvalitou JPEG 50, cílovým podporovaným rozlišením 320x240 a prodlevou 25 ms. Rodič dál měří průměrné FPS; oba telefony zobrazují počet a průměrnou dobu HTTPS požadavků při živé fázi bez úvodního připojení. Bez změny serveru, nové závislosti či výchozího nastavení zvuku. Původní režimy pěti snímků zůstávají. Zrychlení je nutné změřit; stále jde o omezený JPEG test, nikoli produkční transport.

Android 0.0.78 / server 0.0.12 nahrazují dotazování při náhledu 40 snímků trvalým binárním WSS relayem (náhled V3). Ověření CA serveru a jména hostitele bez přesměrování; vnitřní vzájemné TLS 1.3 s otisky a místní oprávnění zůstávají povinné. Bez Base64 a HTTP dotazu na každý záznam. Testy pěti snímků i zvuk beze změny. Pevně určené závislosti OkHttp 4.12.0 a serverové websockets 16.0 vyžadují audit a aktualizaci před vydáním. Aktualizuj oba telefony a server. FPS měří příjemce; bez záruky výkonu, video kodeku a veřejného nasazení.

Android 0.0.78 zobrazuje číselný HTTP stav v diagnostice kamery. WAIT_PEER s HTTP_404 naznačuje chybějící cestu proxy nebo starý backend; HTTP_403 odmítnuté WebSocket spojení; HTTP_502 problém spojení proxy s backendem. Samotný kód neurčuje přesnou příčinu. Server a ověřování médií se nemění.

Android 0.0.78 mění pouze zdroj kamery pro náhled 40 snímků přes WSS na průběžný Camera2 YUV stream. Pracovní vlákno bere nejnovější dostupný snímek, převádí YUV s ohledem na krok řádků a pixelů na NV21, místně kóduje JPEG a přenáší beze změny ověřeného TLS rámování. Podporované sudé rozměry celého snímku do 307200 bodů, cíl 320x240. Bez fronty snímků v aplikaci, nové knihovny či změny serveru. Chůvička měří průměr snímání/kódování a odeslání/potvrzení, rodič FPS příjmu. Stále omezený test v popředí, bez souběžného zvuku a produkčního hlídání. Kompatibilita a výkon vyžadují test.

Android 0.0.78 překrývá místní kódování JPEG a přenos s jediným nahraditelným čekajícím snímkem. Vyřazené buffery se nulují; TLS vlastní jen jedno pracovní vlákno. Náhled V4 spojuje hlavičku s prvními daty, zachovává mezilehlá potvrzení po 32 KiB a na konci používá jen potvrzení dekódovaného snímku. Aktualizuj oba telefony. Testy pěti snímků, zvuk, server a Caddy beze změny. Průměry časů platí pro odeslané snímky; snímání a přenos se mohou překrývat a jejich časy nelze prostě sečíst. Bez záruky FPS nebo produkčního hlídání.

## Sestavení aplikace

Potřebujete JDK 17, Android SDK 36, Build Tools 36.0.0 a Gradle 8.13. Nastavte proměnnou ANDROID_HOME na umístění Android SDK. Ve složce android spusťte:

```bash
gradle :app:assembleDebug
```

Výsledné testovací APK najdete v:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Pomocí důvěryhodné instalace Gradle 8.13 lze vytvořit Gradle Wrapper:

```bash
gradle wrapper --gradle-version 8.13 --distribution-type bin --gradle-distribution-sha256-sum 20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78
```

## Test HTTPS (vývojová verze, test na telefonu zatím neproběhl)

V nastavení serveru uložte jeho HTTPS adresu bez cesty. U veřejně důvěryhodného certifikátu není import nutný. U vlastní certifikační autority Caddy získejte veřejný kořenový certifikát a jeho otisk SHA-256 nezávisle přímo ze serveru. Například:

```bash
sudo openssl x509 -in /var/lib/caddy/.local/share/caddy/pki/authorities/local/root.crt -noout -fingerprint -sha256
```

Do telefonu zkopírujte pouze veřejný root.crt. Zadejte otisk do aplikace (hexadecimální znaky, dvojtečky volitelné), importujte soubor a zvolte Otestovat připojení. Jde o otisk certifikátu ve formátu DER, nikoli hash souboru PEM. Důvěra platí pouze pro uloženou adresu serveru a při změně adresy se odstraní. Kontrola názvu serveru zůstává zapnutá, přesměrování jsou odmítnuta. Instalace certifikátu do systému není nutná. Úspěšný test neznamená, že běží hlídání.

## Plán vývoje

- Android 8+ (API 26), čeština a angličtina, nativní Kotlin a Compose.
- Vlastní server pro lokální i internetové spojení; webová rodičovská jednotka pro iOS a počítače.
- Samostatné pojmenované pozvánky s unikátními jednorázovými přihlašovacími údaji, atomickým uplatněním, trvalými odvolatelnými relacemi, expirací a oprávněními. Ukládání pouze hashů přihlašovacích údajů; autentizace a autorizace všech mediálních spojení; žádná hesla v URL ani protokolech.
- Šifrovaný přenos, alarm při ztrátě spojení, stav baterie, žádné záznamy médií, testy na skutečných zařízeních.
- F-Droid, dobrovolné příspěvky přes BTC a Lightning, bez povinného cloudu či předplatného.

Žádná z těchto monitorovacích funkcí zatím není v prototypu implementována.
