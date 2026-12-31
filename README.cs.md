# Open Baby Monitor – otevřená dětská chůvička

[English](README.md) | **Čeština**

Open-source chůvička s vlastním serverem. Jedna Android aplikace má sloužit jako dětská i rodičovská jednotka. Pro iPhone, iPad a počítače plánujeme také webovou rodičovskou jednotku.

**Vývojový prototyp (Android 0.0.69, server 0.0.10) – zatím nejde o funkční chůvičku. Nepoužívejte jej k hlídání dítěte.** Šifrovaný zvuk, vzájemné ověření telefonů, detekce výpadku, obnova spojení a služba Androidu na pozadí jsou experimentální. Obraz a produkční bezpečnostní alarmy zatím nejsou dostupné. Předchozí verze HTTPS, objevování, párování, vzájemného TLS, zvuku, obnovy a ověřeného ukončení byly vyzkoušeny na dvou telefonech; nepřetržitý režim v popředí byl také vyzkoušen; zamknutý displej čeká na test.

[Bezpečnostní architektura a podmínky před spuštěním médií (anglicky)](docs/security-architecture.md)

## Kde začít

| Část | Kam patří | Návod |
| --- | --- | --- |
| Android aplikace | Telefon s Androidem 8 nebo novějším (API 26+) | [Zdrojové kódy a sestavení APK](android/README.cs.md) |
| Server | Raspberry Pi / kompatibilní Linux | [Instalace serveru a diagnostika](server/README.cs.md) |
| Webová rodičovská jednotka | iPhone, iPad, počítač | Plánováno, zatím není dostupná |

Složka android obsahuje zdrojové kódy, nikoli hotový instalační soubor APK. Aplikace zatím není dostupná na F-Droidu ani jako podporované vydání pro běžné uživatele. Vývojáři mohou sestavit testovací APK podle českého návodu výše.

## Vyzkoušení serverového prototypu

Na čistém Raspberry Pi OS / Debianu 13 ARM64 nainstalujte potřebné nástroje:

```bash
sudo apt update
sudo apt install git python3-venv python3-pip curl ca-certificates iproute2
git clone https://github.com/Z7XQ9/open-baby-monitor.git
cd open-baby-monitor
```

Před spuštěním si prohlédněte [instalační skript](server/install.sh), [závislosti](server/requirements.txt) a [systémovou službu](server/chuvicka-server.service).

```bash
sudo bash server/install.sh
curl -q -fsS http://127.0.0.1:3200/health; echo
```

Instalátor vytvoří samostatný systémový účet a zpřístupní API pouze na localhostu. Nenastavuje HTTPS ani router. Nezpřístupňujte tento prototyp internetu. Podrobnosti, omezení a řešení problémů najdete v [českém návodu serveru](server/README.cs.md).

## Plánovaná architektura

```mermaid
flowchart TD
    A["Android – dětská jednotka"] -. "plánovaná zabezpečená signalizace" .-> S["Vlastní server"]
    B["Android – rodičovská jednotka"] -. "plánovaná zabezpečená signalizace" .-> S
    C["Webová jednotka – plánováno"] -. "plánovaná zabezpečená signalizace" .-> S
    A -. "plánovaný přenos WebRTC" .-> B
    A -. "plánovaný přenos WebRTC" .-> C
```

## Stav vývoje

- [x] Prototyp uživatelského rozhraní Androidu v češtině a angličtině
- [x] Testovací endpoint FastAPI a skript pro čistou instalaci
- [x] První test čisté instalace na Raspberry Pi 5 ARM64
- [x] Ruční test lokálního HTTPS s Caddy a výslovně důvěryhodnou vývojovou certifikační autoritou (není součástí instalátoru)
- [ ] Android UI 0.0.69: ruční volba jazyka, posouvání mezi režimy, animované nadpisy, pevné ozubené kolo a vysouvací spodní ikony (čeká na test telefonu)
- [ ] Společné červené/vypnuté a zelené/aktivní tlačítko ukázky, rozbalovací simulované chyby a potvrzení vypnutí (pouze grafická ukázka, čeká na test telefonu)
- [ ] Přepínání kamery s potvrzením a baterka (pouze grafická ukázka, čeká na test telefonu)
- [ ] Stav sítě telefonu, systémové nastavení připojení a ukázkový seznam rodičovských jednotek
- [ ] Test HTTPS z Androidu a nastavení důvěry pro vlastní server (kód připraven, čeká na ověření na telefonu)
- [ ] QR párování, unikátní jednorázové přihlašovací údaje, pojmenované a odvolatelné přístupy
- [ ] Živý zvuk a obraz přes WebRTC, stav baterie a alarmy při ztrátě spojení
- [ ] Bezpečný přístup přes internet a webová jednotka pro iOS a počítače
- [ ] Aktualizační a odinstalační skripty, reprodukovatelná vydání, F-Droid
- [ ] Dobrovolné příspěvky přes BTC a Lightning

## Soukromí a cíle projektu

Bez povinného cloudu a předplatného, bez pořizování záznamů zvuku a obrazu, se šifrovanou komunikací a výslovnou kontrolou přístupu. Jde o cíle projektu, nikoli o záruky zabezpečení současného prototypu.

## Licence

[Apache License 2.0](LICENSE).
