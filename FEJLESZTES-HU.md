# Moonlight DSX+ fejlesztési lista

A Cloud két fork-összefoglalójának állapota a v0.8.7 kiadási kód és az eddigi készülékpróbák alapján. A kiadási előzmények a [changelogban](CHANGELOG.md) vannak.

## Kiadott fejlesztések

| Fejlesztés | Kiadás és állapot | Készülékpróba |
| --- | --- | --- |
| Kapcsolódás megszakítása | **v0.8.** Kilépéskor lezárja a függő hostkérést, és felszabadítja a következő kapcsolódást. | A megszakítás utáni azonnali újracsatlakozás külön próbája még nyitott. |
| Mentés és újracsatlakozás | **v0.8.** Felbontást, képkocka-időzítést és bitrátát ment, majd a futó hostapphoz csatlakozik vissza. | Futó és időközben leállított hostappal is ellenőrizendő. |
| Sunshine monitorválasztó | **v0.8.** A gyorsmenüből az 1–12. monitor Sunshine-billentyűparancsa küldhető. | Többmonitoros PC-n még nincs visszajelzés. |
| DualSense teszt és akku | **v0.8.** Külön bemeneti, rezgés-, HD-haptika- és ravaszteszt. **v0.8.2** óta akku és beérkező események, **v0.8.6** óta akku a gyorsmenüben is. | A tesztképernyő és az akkuszint működik az EF-61W-n. A bal HD-haptikapulzus időnként csak második indításra érezhető. A gyorsmenüben az akku még külön készülékpróbára vár. |
| Snapdragon gyorsdekódolás | **v0.8.** Opcionális, alapból kikapcsolt mód, normál dekódolásra visszaállással. Az aktív módot jelzi a statisztika. | Az S23-on mérhető késés, stabilitás és melegedés nincs összevetve. |
| Álló nézet és egérkövető zoom | **v0.8.** Álló mód, közös egérkövetés és fekvő indítási javítás. **v0.8.4.** A pásztázás a látható képhez igazodik, álló módban 6× zoom. | Fekvő módban a követés működött. Az álló nézet korábban elcsúszott, a v0.8.4-es módosítás újrapróbája nyitott. |
| Projektoros kezelés | **v0.8.2–v0.8.3.** Touchpad egérmód, Options és további gombparancsok, bemeneti diagnosztika. **v0.8.6.** Jobb szélre helyezett fekvő gyorsmenü. | Az Options megnyitja a gyorsmenüt, az egér és a menübeli kapcsoló működik az EF-61W-n. A távirányító OK, a PS és a Mute nem vált be ezen a készüléken. A fekvő elrendezés újrapróbája nyitott. |
| Android TV hang és kép | **v0.8.1.** Pufferelt hang, hangkimenet- és videódekóder-helyreállítás. **v0.8.6.** Pontosabb Sunshine-indítási hibaüzenetek és gyorsítótárazott HTTPS-port frissítése. | A korábbi Desktop hiba ugyanazon régebbi kliensen később magától eltűnt. Az oka nincs igazolva. Az egyórás fagyás és a robotossá váló hang hosszú próbája nyitott. |

## Nyitott ötletek

| Ötlet | Mi van meg, és mi hiányzik? |
| --- | --- |
| Zoom és billentyűzet | A kép jelenleg középre próbálja húzni az egeret. A képszélhez kötött követés, az elfordításkor megőrzött fókuszpont és a billentyűzet fölé illesztett videó még hiányzik. |
| S23-, EF-61W- és alkalmazásprofilok | Vannak menthető globális streambeállítások. Névvel mentett profil, hosthoz vagy játékhoz rendelés és a profilból való gyorsindítás még nincs. |
| TV-s fókusz és EF-61W-diagnosztika | A gyorsmenü és a DualSense bemeneti diagnosztika elkészült. A teljes távirányítós fókusz, a legutóbbi játékok, valamint a fekete kép, a dekóder és a kontrollerakadás elkülönített naplózása nyitott. A Sony/TCL-specifikus javítások Epsonon nincsenek igazolva. |
| Részletes streamstatisztika | Már látszik a fogadott és megjelenített FPS, a dekóder neve és átlagos dekódolási ideje, a hálózati képkockavesztés és az RTT. Külön dekódolt FPS és megosztható hibajelentés még nincs. |
| Audiohaptika | Van hangalapú és rumble-ből számított HD-haptika, állítható erősség és pufferelés. A beszédszűrés és a névvel menthető erősségprofilok még hiányoznak. |
| Telefonos bevitel | Van képernyőbillentyűzet, szerkeszthető képernyőkontroller és alap tollbemenet. A külön Ctrl/Alt/Shift/Win sáv, az egyedi gyorsgombok, a tükrözött stickkiosztás, a tollnyomás görbéje és a választható natív többujjas bevitel még nyitott. |
| Automatikus visszatérés | A kézi újracsatlakozás és az Android kép a képben mód elérhető. Lezárt képernyő vagy alkalmazásváltás után megszakadt stream automatikus folytatása nincs. |
| Egyéb célzott ötletek | Külső kijelzős vezérlés, egyedi trackpad-tengelybeállítások és a forkok eszközspecifikus kontrollerjavításai külön feladatok. |

A PC-n natív DualSense-ként megjelenő kontrollerhez és a játék által előállított haptikai hullámformához megfelelő Windows-host kell. A megszakítás nélküli felbontás- vagy bitrátaváltás szintén hosttámogatást igényel. A jelenlegi mentés és újracsatlakozás működési módja külön funkció.
