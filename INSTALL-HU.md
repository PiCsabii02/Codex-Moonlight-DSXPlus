# Telepítés és használat

## Android app

1. Töltsd le a legfrissebb `app-nonRoot-debug.apk` fájlt a [DSX+ fork nyilvános GitHub Releases oldaláról](https://github.com/PiCsabii02/Codex-Moonlight-DSXPlus/releases).
2. Androidon engedélyezd az APK-t letöltő alkalmazásnak az „Ismeretlen alkalmazások telepítése” engedélyt, majd nyisd meg a letöltött APK-t.
3. Engedélyezd a Moonlightnak a közeli eszközök/Bluetooth hozzáférést, és párosítsd a DualSense-t az Android eszközzel.
4. Indíts Moonlight streamet. A jobb felső gyorsmenüben állítható a képernyő, a nagyítás, a triggerrezgés, a haptics, az overlay, a statisztika és az egérérzékenység.

Az EF-61W projektoron is Androidos APK-ként telepíthető, ha az eszköz engedélyezi a külső forrásból telepítést. Az APK-nak azonos aláírásúnak kell lennie a frissítésekhez; a GitHubon kiadott Moonlight buildet használd.

A kezdőképernyő földgömb ikonjával választhatsz az alapértelmezett **English** és a **Magyar (WIP)** között. Az új feliratok először angolul készülnek. A hiányzó magyar fordításokat az 1.0 kiadáshoz pótoljuk.

## SimHub és DSX

1. Töltsd le a kiadáshoz csatolt `User.SimHubDsxTriggers.dll` fájlt.
2. Lépj ki SimHubból, és másold a DLL-t a SimHub plugin mappájába, a jelenlegi telepítésben ez `C:\Program Files (x86)\SimHub\User.SimHubDsxTriggers.dll`.
3. Indítsd újra SimHubot és DSX-et. A SimHub pluginban használd a **Test direct DSX trigger vibration** gombot a PC-hez közvetlenül csatlakoztatott DualSense próbájához.
4. Moonlight használatakor a telefon/projektor IP-címe szerepeljen a SimHub klienslistájában. Mindkét oldalon állíts be saját, legalább 8 karakteres bridge kulcsot; a projekt szándékosan nem tartalmaz alapértelmezett kulcsot.
5. Frissítéshez nyisd meg a **Settings → Gamepad settings → Check for app updates** sort. Első alkalommal engedélyezd, hogy a Moonlight frissítést kérjen az Androidtól. Minden telepítést az Android telepítőjében külön jóvá kell hagyni.

A PC alvó módba küldéséhez SimHubnak futnia kell, a plugin kliens-IP-listájában szerepelnie kell az aktuális Moonlight eszköz IP-címének, és a Windows tűzfalon engedélyezni kell a bejövő UDP 6970 forgalmat a privát hálózaton.

## PC-vezérlés

A PC menüjében a **Sunshine indítása** és a **PC újraindítása** akkor is elérhető, ha a Sunshine éppen áll. Ehhez a PC-n futnia kell a SimHubnak a kiadáshoz mellékelt új DLL-lel. A SimHubban a **DSX Triggers → Moonlight PC control → Copy PC control key** gombbal másold ki a kulcsot, majd illeszd be a **Moonlight → Beállítások → Gamepad beállítások → SimHub PC-vezérlési kulcs** mezőbe. A projektor vagy a telefon címe szerepeljen a SimHub klienslistájában, és az UDP 6970 legyen elérhető a privát hálózaton.

A Sunshine indításához a SimHubot futtató Windows-fióknak joga kell legyen a telepített `SunshineService` szolgáltatás indításához. Az újraindítást a Moonlightban jóvá kell hagyni.

## Gyorsmenü

- **Testreszabás**: funkciók megjelenítése vagy elrejtése. Itt kapcsolható vissza a külső billentyűzetgomb is.
- **Billentyűzet**: a gyorsmenü fejlécében található. Megnyomásra bezárja a menüt és megnyitja a billentyűzetet.
- **Streambeállítások**: álló streamnézet telefonon, felbontás, képkocka-időzítés és bitráta. Mentés után a következő csatlakozáskor lépnek életbe. A **Mentés és újracsatlakozás** rögtön a már futó játékhoz próbál visszacsatlakozni.
- **Monitorváltás (Sunshine)**: válassz a PC-n elérhető monitorok számai közül. A kliens a Sunshine Ctrl+Alt+Shift+F1–F12 parancsát küldi; a számozást és a váltást a host kezeli.
- **Menüsorrend módosítása**: kijelölt elemet fel/le mozgatja.
- **Nagyító**: be/ki kapcsolás; a `+` és `−` állítja a nagyítás mértékét.
- **3 ujjas zoom és pásztázás**: három ujjal csippentve nagyít/kicsinyít, három ujjal húzva mozgatja a nagyítási ablakot. Két ujjal továbbra is lehet görgetni.
- **Egérkövető zoom**: a nagyított kép a kliens egérmozgása alapján pásztáz. A relatív egérmód becsült pozícióval dolgozik. Az S23-on és az EF-61W-n még ellenőrizni kell.
- **Rumble to haptics** és **Audio-based haptics**: külön kapcsolható.
- A trigger küszöb 0–255 között, a triggerrezgés erőssége 1–100 között állítható.

## Helyi DualSense teszt

A **Beállítások → Gamepad beállítások → DualSense teszt** képernyőn stream nélkül ellenőrizheted a gombokat, a karokat és a ravaszokat. Bluetooth-on külön indítható rövid rezgés, bal és jobb HD haptika, valamint L2 és R2 impulzus. A kijelzett Bluetooth-visszajelzés a kiküldést mutatja; a rezgést vagy impulzust a kontrolleren kell ellenőrizni.

## Kísérleti Snapdragon gyorsdekódolás

Kompatibilis telefonon a **Beállítások → Haladó beállítások → Kísérleti Snapdragon gyorsdekódolás** a következő streamnél próbálható ki. A funkció alapból ki van kapcsolva. Ha a kodek elutasítja a beállítást vagy hibát jelez, az app a normál dekódolásra áll vissza. A statisztikában a dekóder neve mellett látszik, ha az új mód aktív. Az S23-on mérendő a tényleges késleltetés és fogyasztás.

## Ismert korlátok

- A triggerrezgés még hardveres ellenőrzést igényel az S23-mal és az EF-61W-vel. A SimHub **Test direct DSX trigger vibration** funkciója segít elkülöníteni a Moonlight kimenetét a kontroller/DSX viselkedésétől.
- A jelenlegi LED-beállítás stabil meleg színt állít be; játékeseményekhez kötött LED-effektek külön fejlesztési lépést igényelnek.


## Kiadás az alkalmazáson belüli frissítéshez

A verzió maradjon `0.x`, amíg a projekt gazdája külön nem kéri az 1.0 kiadást.

A GitHub kiadásban a címke kövesse az alkalmazás verzióját (például `v0.8`), és az APK neve legyen `app-nonRoot-debug.apk`. Az előző kiadáshoz képest növeld a `versionCode`-ot. Az APK csomagneve a telepített kiadásokhoz igazodva `com.limelight.debug`.

A NonRootDebug buildet a meglévő kiadási kulccsal kell aláírni. Tartsd a kulcsot és a jelszavakat privát helyen, a repón kívül. Feltöltés előtt futtasd az `apksigner verify --print-certs app-nonRoot-debug.apk` ellenőrzést. A kiadási tanúsítvány SHA-256 ujjlenyomata a v0.5 és v0.7 ellenőrzött APK-ja szerint:

```text
f72fbaaafbbf9939689b3101adabcc36f221f6faf6833b2701a7a4123167820b
```

A Cloudban az `ANDROID_BUILD_TOOLS` az Android SDK build tools könyvtárára, a `MOONLIGHT_RELEASE_KEYSTORE` pedig a privát keystore fájlra mutasson. Több kulcsot tartalmazó tárolónál add meg a `MOONLIGHT_RELEASE_KEY_ALIAS` értékét is. A jelszó megadható a parancs kérdésére vagy privát Cloud változóként (`MOONLIGHT_RELEASE_STORE_PASSWORD`, `MOONLIGHT_RELEASE_KEY_PASSWORD`).

```sh
bash scripts/sign-release-apk.sh \
  app/build/outputs/apk/nonRoot/debug/app-nonRoot-debug.apk \
  /privat/elozo-kiadas.apk v0.8 /privat/kiadas
```

A parancs az eredeti tanúsítvánnyal aláírt előző APK-hoz hasonlítja a csomagnevet és a verziókódot. A közzétehető fájlt csak akkor adja ki, ha az új aláírás is egyezik az eredetivel.

A frissítő a nyilvános GitHub-kiadás APK-ját használja és a GitHub által megadott SHA-256 fájlkivonatot is ellenőrzi. Az új kiadást csak a fenti ujjlenyomattal ellenőrzött APK-val tedd közzé.
