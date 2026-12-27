# Moonlight DSX+ fejlesztési lista

Ez a lista a forkokból kiválasztott ötletek állapotát követi. A sikeres build és a fizikai eszközpróba külön lépés.

## Beépítve a v0.8 fejlesztői ágába

| Fejlesztés | Állapot | Fizikai ellenőrzés |
|---|---|---|
| Kapcsolódás megszakítása | Kilépéskor a kliens leállítja a függő kérést, és csak a saját natív kapcsolatát zárja le. | Kapcsolódás közben vissza, majd rögtön új csatlakozás. |
| Újracsatlakozás a gyorsmenüből | A mentett beállításokkal a futó hostappot próbálja folytatni. | Bitráta vagy tájolás módosítása, majd mentés és újracsatlakozás; próba leállított hostjáték mellett is. |
| Monitorváltó a gyorsmenüben | A kiválasztott 1–12. monitorhoz elküldi a Sunshine billentyűparancsát. | Legalább két kijelzős Sunshine hoston váltás az S23-mal és az EF-61W távirányítójával. |
| Kísérleti Snapdragon gyorsdekódolás | Kompatibilis eszközön külön kapcsoló, alapból kikapcsolva. A kodek hibájánál normál dekódolásra vált. | S23-on azonos streambeállításokkal összevetni a késést, a stabilitást és a melegedést. |

## Következő beépítések

1. **DualSense teszt és diagnosztika.** A készülék, jogosultság és kimenet állapota, külön rezgés-, haptika- és triggerteszt.
2. **Zoom és álló nézet finomítása.** Szélsávos egérkövetés és a videó illesztése a telefonos billentyűzet fölé.
3. **S23 és EF-61W profil, valamint TV távirányítós fókusz.** Elmenthető streambeállítások és D-pad navigáció.
4. **EF-61W diagnosztika.** A dekóder, a kép és a kontroller viselkedésének elkülönített naplózása; eszközmérés után lehet dönteni kompatibilitási kapcsolóról.

## Külön vizsgálandó

A natív PC-s DualSense felismerés és játékból érkező haptika kompatibilis Windows hostot kíván. A valódi, megszakítás nélküli felbontás- és bitrátaváltást szintén a host képességeihez kell kötni.
