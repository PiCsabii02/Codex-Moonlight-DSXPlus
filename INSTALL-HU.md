# Telepítés és használat

## Android app

1. Töltsd le a legfrissebb `app-nonRoot-debug.apk` fájlt a [DSX+ fork nyilvános GitHub Releases oldaláról](https://github.com/PiCsabii02/Codex-Moonlight-DSXPlus/releases).
2. Androidon engedélyezd az APK-t letöltő alkalmazásnak az „Ismeretlen alkalmazások telepítése” engedélyt, majd nyisd meg a letöltött APK-t.
3. Engedélyezd a Moonlightnak a közeli eszközök/Bluetooth hozzáférést, és párosítsd a DualSense-t az Android eszközzel.
4. Indíts Moonlight streamet. A jobb felső gyorsmenüben állítható a képernyő, a nagyítás, a triggerrezgés, a haptics, az overlay, a statisztika és az egérérzékenység.

Az EF-61W projektoron is Androidos APK-ként telepíthető, ha az eszköz engedélyezi a külső forrásból telepítést. Az APK-nak azonos aláírásúnak kell lennie a frissítésekhez; a GitHubon kiadott Moonlight buildet használd.

## SimHub és DSX

1. Töltsd le a kiadáshoz csatolt `User.SimHubDsxTriggers.dll` fájlt.
2. Lépj ki SimHubból, és másold a DLL-t a SimHub plugin mappájába, a jelenlegi telepítésben ez `C:\Program Files (x86)\SimHub\User.SimHubDsxTriggers.dll`.
3. Indítsd újra SimHubot és DSX-et. A SimHub pluginban használd a **Test direct DSX trigger vibration** gombot a PC-hez közvetlenül csatlakoztatott DualSense próbájához.
4. Moonlight használatakor a telefon/projektor IP-címe szerepeljen a SimHub klienslistájában. Mindkét oldalon állíts be saját, legalább 8 karakteres bridge kulcsot; a projekt szándékosan nem tartalmaz alapértelmezett kulcsot.
5. Frissítéshez nyisd meg a **Settings → Gamepad settings → Check for app updates** sort. Első alkalommal engedélyezd, hogy a Moonlight frissítést kérjen az Androidtól. Minden telepítést az Android telepítőjében külön jóvá kell hagyni.

A PC alvó módba küldéséhez SimHubnak futnia kell, a plugin kliens-IP-listájában szerepelnie kell az aktuális Moonlight eszköz IP-címének, és a Windows tűzfalon engedélyezni kell a bejövő UDP 6970 forgalmat a privát hálózaton.

## Gyorsmenü

- **Testreszabás**: funkciók megjelenítése vagy elrejtése.
- **Menüsorrend módosítása**: kijelölt elemet fel/le mozgatja.
- **Nagyító**: be/ki kapcsolás; a `+` és `−` állítja a nagyítás mértékét.
- **3 ujjas zoom és pásztázás**: három ujjal csippentve nagyít/kicsinyít, három ujjal húzva mozgatja a nagyítási ablakot. Két ujjal továbbra is lehet görgetni.
- **Egérkövető zoom**: WIP, jelenleg nem működik.
- **Zoom follows mouse**: a nagyított kép a kurzor pozíciójához igazodik.
- **Rumble to haptics** és **Audio-based haptics**: külön kapcsolható.
- A trigger küszöb 0–255 között, a triggerrezgés erőssége 1–100 között állítható.

## Ismert korlátok

- A triggerrezgés még hardveres ellenőrzést igényel az S23-mal és az EF-61W-vel. A SimHub **Test direct DSX trigger vibration** funkciója segít elkülöníteni a Moonlight kimenetét a kontroller/DSX viselkedésétől.
- A jelenlegi LED-beállítás stabil meleg színt állít be; játékeseményekhez kötött LED-effektek külön fejlesztési lépést igényelnek.
