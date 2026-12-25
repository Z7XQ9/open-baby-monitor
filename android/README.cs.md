# Open Baby Monitor – Android 0.0.1

[English](README.md) | **Čeština** | [Úvod projektu](../README.cs.md)

Pouze prototyp uživatelského rozhraní. Živý přenos, síťová komunikace ani přístup ke kameře a mikrofonu zatím nejsou implementovány. Nepoužívejte jej k hlídání dítěte.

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

## Plán vývoje

- Android 8+ (API 26), čeština a angličtina, nativní Kotlin a Compose.
- Vlastní server pro lokální i internetové spojení; webová rodičovská jednotka pro iOS a počítače.
- Samostatné pojmenované pozvánky s unikátními jednorázovými přihlašovacími údaji, atomickým uplatněním, trvalými odvolatelnými relacemi, expirací a oprávněními. Ukládání pouze hashů přihlašovacích údajů; autentizace a autorizace všech mediálních spojení; žádná hesla v URL ani protokolech.
- Šifrovaný přenos, alarm při ztrátě spojení, stav baterie, žádné záznamy médií, testy na skutečných zařízeních.
- F-Droid, dobrovolné příspěvky přes BTC a Lightning, bez povinného cloudu či předplatného.

Žádná z těchto monitorovacích funkcí zatím není v prototypu implementována.
