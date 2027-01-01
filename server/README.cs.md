# Open Baby Monitor – server 0.0.12

[English](README.md) | **Čeština** | [Úvod projektu](../README.cs.md)

Vývojový prototyp: /health a první párování jednorázovým kódem. Kamera, mikrofon, nahrávání, webový klient ani vzdálený přístup zatím nejsou implementovány. Nepoužívejte jej k hlídání dítěte.

## Instalace na čistý Raspberry Pi OS / Debian 13 ARM64

Předpoklady: Python 3 (s venv), git, curl, ca-certificates, iproute2 a systemd. Aktualizace operačního systému nainstalujte samostatně.

```bash
sudo apt update
sudo apt install git python3-venv python3-pip curl ca-certificates iproute2
git clone https://github.com/Z7XQ9/open-baby-monitor.git
cd open-baby-monitor
```

Verze závislostí vycházejí z prvního ručně instalovaného prototypu. Automatický instalátor prošel 25. 12. 2026 prvním testem čisté instalace na Raspberry Pi 5 / Debian 13 ARM64 s Pythonem 3.13.5. Jde o test jediného prostředí, nikoli plošné ověření kompatibility. Kontrolní hashe závislostí a ověření na dalších platformách jsou plánovány.

Z kořenové složky repozitáře si prohlédněte [instalátor](install.sh), [závislosti](requirements.txt) a [systémovou službu](chuvicka-server.service). Poté spusťte:

```bash
sudo bash server/install.sh
```

Instalátor odmítne přepsat existující instalaci nebo účet, používá samostatný systémový účet bez možnosti přihlášení, adresář aplikace vlastněný uživatelem root a izolované virtuální prostředí Pythonu. Vytvoří službu systemd, zkontroluje dostupnost API a teprve poté povolí automatické spuštění po startu.

Nenastavuje Caddy, firewall ani router. API naslouchá pouze na 127.0.0.1:3200. Žádné domény ani přihlašovací údaje nejsou pevně zadané v kódu.

## Ověření funkčnosti

```bash
systemctl status chuvicka-server.service --no-pager
curl -q -fsS http://127.0.0.1:3200/health; echo
sudo ss -ltnp 'sport = :3200'
```

Očekávaná odpověď testovacího API:

```json
{"status":"ok","service":"open-baby-monitor","version":"0.0.3"}
```

## Volitelné vyhledávání v místní síti (HTTPS již nastaveno)

Pokud Caddy již poskytuje HTTPS na TCP 443, nainstalujte Avahi a oznamte službu v místní síti:

    sudo apt install avahi-daemon avahi-utils
    sudo install -m 0644 server/open-baby-monitor.service.xml /etc/avahi/services/open-baby-monitor.service
    avahi-browse -rt _obm._tcp

Příkazy spusťte z kořene repozitáře. Oznamuje se pouze IPv4 na místních rozhraních povolených v Avahi; používejte jen v důvěryhodné LAN, případně rozhraní Avahi omezte. Příkazy nemění router, firewall, Caddy ani API. HTTPS musí být dostupné a certifikát musí odpovídat vybrané adrese. Nalezení serveru neověřuje jeho identitu, aplikace stále vyžaduje důvěryhodný certifikát. Odebráním souboru služby oznámení zrušíte. Verze API zůstává 0.0.3.

## Diagnostika problémů

```bash
sudo journalctl -u chuvicka-server.service -n 50 --no-pager
```

Pokud instalace selže, nespouštějte ji znovu naslepo: mohou zůstat částečně vytvořené soubory nebo účet. Nejprve zkontrolujte chybu. Tento první instalátor je záměrně určen pouze pro čistou instalaci. Aktualizační a odinstalační nástroje zatím nejsou implementovány.

## První test párování

Po aktualizaci služby vytvořte soukromý registrační kód s platností 10 minut:

    sudo -u chuvicka_api /opt/chuvicka-server/.venv/bin/python /opt/chuvicka-server/main.py --enroll-code

V Caddy zpřístupněte vedle /health pouze GET /api/v1/status a POST /api/v1/enroll, /api/v1/invite, /api/v1/redeem, /api/v1/revoke-parents směrem k lokálnímu API. Zachovejte ověřované HTTPS. V globálním nastavení Androidu zaregistrujte chůvičku, vytvořte kód pro rodiče a použijte ho na druhém telefonu. Ověřte oba přístupy. SQLite ukládá jen hashe kódů a tokenů; pozvánky platí deset minut a spotřebují se atomicky. Odvolání zatím odebere všechny rodiče dané chůvičky. Zapomenutí přístupu v telefonu jej neodvolá na serveru. QR ani média zatím nejsou implementovány. Nezpřístupňujte internetu. Test transakcí spustíte ze server/: /opt/chuvicka-server/.venv/bin/python -m unittest test_pairing.

## Seznam rodičů

GET /api/v1/status nyní vrací vlastníkovi chůvičky až 100 ID oprávněných rodičů a celkový počet. Rodič seznam nezíská; odvolané přístupy jsou vynechány. Stávající databáze a tokeny zůstávají platné; nové cesty Caddy nejsou potřeba. Nejde o stav živého připojení.

## Vypnutí a obnovení přístupu

Server 0.0.4 přidává POST /api/v1/parent-access (JSON id a logická hodnota allowed). Přidejte přesně tuto cestu do stávajícího seznamu povolených POST cest Caddy. Přístup mění pouze vlastnící chůvička. Vypnutý token je odmítán až do obnovení, odvolaný token obnovit nelze. SQLite automaticky přidá sloupec allowed (výchozí true). Před aktualizací zálohujte databázi. Živá média ani koncové kryptografické vynucení zatím neexistují.

## Individuální správa a odhlášení

Server 0.0.5 přidává POST /api/v1/parent-manage a /api/v1/leave; obě přesné cesty přidejte do povolených POST cest Caddy. Jména se ukládají do SQLite s doplňující migrací. Pouze vlastnící chůvička může přejmenovat nebo trvale odebrat rodiče; rodič odvolá jen vlastní token i při vypnutí nebo předchozím odvolání. Před aktualizací zálohujte databázi. Stávající tokeny zůstávají zachovány.

## Předávání testu identity

Server 0.0.6 přidává POST /api/v1/identity-test; přidejte tuto přesnou cestu do povolených POST cest Caddy. Předává omezené veřejné klíče, výzvy a podpisy mezi oprávněnými jednotkami. Jedna dočasná zpráva na zařízení, platnost 120 sekund (úklid při dalších transakcích). Server neurčuje důvěru protějšků. Nepřenáší média ani dešifrovací klíče. Doplnění tabulky zachová párování. Před aktualizací zálohujte databázi.

## Diagnostika TLS přes server

Přidejte POST /api/v1/tls-relay-test do povolených cest Caddy. Pouze jeden proces Uvicorn. Server páruje aktivní přístupy dítěte a rodiče a opačné směrovací štítky; v RAM má omezené fronty neprůhledných bajtů (64 pokusů, 120 sekund, 128 KiB na odesílatele), odmítá chybné pořadí. Vnitřní TLS neukončuje a provoz neukládá do SQLite. Fronty se odstraní při dalším požadavku po vypršení platnosti nebo restartu. Nejde o mediální transport. Bez nových závislostí.

## Experiment přenosu zvuku

Přidejte POST /api/v1/audio-relay-test do povolených cest Caddy. Oddělený relay v RAM, nejvýše 16 pokusů, platnost 120 sekund, 2 MiB na odesílatele a 64 KiB ve frontě příjemce. Limity původní diagnostiky TLS se nemění. Server předává neprůhledné TLS záznamy, nedešifruje, neinterpretuje a nenahrává zvuk. Jeden proces. Bez nových závislostí a migrace databáze. Nejde o produkční přenosový server.

## Nepřetržitý zvuk – experiment

Přidejte POST /api/v1/audio-stream-test do seznamu povolených cest Caddy. Odděleno od předchozích testů a diagnostiky identity. Nejvýše 16 pokusů, 64 KiB ve frontě příjemce, 20 sekund neaktivity s obnovou přijatými požadavky. Limit přijatých výměn na pokus: 128 KiB/s a 80 požadavků/s s omezenou rezervou. Bez celkového limitu dat relace. Jeden proces. Jde o omezení zdrojů, nikoli úplnou ochranu proti zneužití. Bez zpracování médií, klíčů, souborů a změny databáze. Prošlé fronty se mažou při dalším požadavku nebo restartu. Nevystavujte veřejně.

## Diagnostika obrazu přes server

Přidejte POST /api/v1/camera-relay-test do povolených cest Caddy. Oddělená omezená fronta, nejvýše 16 pokusů, 64 KiB na příjemce, 12 MiB celkem na odesílatele, 16 000 výměn na pokus, pevná platnost 120 sekund. Bez zpracování obrazu, vnitřních klíčů TLS nebo souborů s daty. Ostatní režimy beze změny. Jeden proces. Nejde o úplnou ochranu proti zneužití ani veřejnou službu.

## Binární relay náhledu

Nainstalujte pevně určené závislosti do stávajícího virtuálního prostředí, main.py a aktualizovanou službu systemd, daemon-reload a restart. V Caddy přidejte samostatný matcher GET /api/v1/camera-preview-ws s hlavičkou Upgrade websocket, reverse_proxy na 127.0.0.1:3200, před výchozí 404. Ostatní cesty a TLS ponechte beze změny. Služba omezuje zprávu na 32 KiB a příchozí frontu na osm, vypíná kompresi a zachovává jeden proces. Nejvýše 16 ověřených slotů, 45 sekund na spárování, 120 sekund aktivního spojení, 35 sekund směrové neaktivity a 12 MiB/16 000 zpráv na odesílatele. Bez originu prohlížeče, otevřených médií, disku a vnitřních klíčů. Nevystavujte veřejně.

## Plán vývoje

Autentizované párování jednotlivých zařízení (QR kódy a jednorázové přihlašovací údaje), výslovné odvolávání přístupu, zabezpečená signalizace a přenos médií přes WebRTC, HTTPS, webová rodičovská jednotka, spolehlivé alarmy při ztrátě spojení a testování instalací a aktualizací.

Nezpřístupňujte tento prototyp internetu.
