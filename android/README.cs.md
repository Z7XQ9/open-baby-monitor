# Open Baby Monitor – Android 0.0.7

[English](README.md) | **Čeština** | [Úvod projektu](../README.cs.md)

Prototyp uživatelského rozhraní a testu HTTPS. Živý přenos, párování ani přístup ke kameře a mikrofonu zatím nejsou implementovány. Nepoužívejte jej k hlídání dítěte.

## Rozhraní 0.0.7

V nastavení aplikace lze zvolit jazyk telefonu, češtinu nebo angličtinu. Úvodní obrazovka je uprostřed tří vodorovně posuvných stránek: vlevo rodičovská a vpravo dětská jednotka. Tlačítka režimů přecházejí na příslušnou stránku animací. Tři nadpisy se při posouvání pohybují a aktivní nadpis se zvětšuje uprostřed; lze na ně i klepnout. Jediné ozubené kolo zůstává vpravo dole na všech třech stránkách a další čtyři ikony se vedle něj vysouvají při přechodu do režimu jednotky. Ozubené kolo otevírá nastavení přenosu (v režimech jednotek), jazyka a serveru. Tah začínejte kousek uvnitř displeje kvůli systémovému gestu Zpět. Mediální ovládání je neaktivní a plánované volby jsou označené. Ikony jsou dočasné vektorové podklady. Čeká na test na telefonu.

Tlačítko dětské jednotky je na úvodní stránce i v dětském režimu ve stejné výšce. Sdílený stav ukázky přepíná zelené spuštění na červené ukončení a pulzující zelenou tečku. Je výslovně označen jako grafická ukázka bez kamery, mikrofonu a přenosu. Změna stránky stav ukázky neruší; restart aktivity jej vynuluje. Indikátor je uvnitř tlačítka vpravo a pod hlavním textem je menší popisek. Vypnutí vyžaduje potvrzení v dialogu uprostřed obrazovky (Ano vlevo, Ne vpravo); zavření dialogu stav nezmění.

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
