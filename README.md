# Puntík – ostrůvek u kamery pro Android

Dříve *Dynamic Island*. Adresa repozitáře, označení aplikace `cz.dynamicisland` i podpis zůstaly, takže aktualizace chodí dál.

Vyladěno pro Pixel 11 Pro, podporuje i Pixel 8 až 10 a Samsung Galaxy S22 až S26 (Android 14 a novější).

Česky a anglicky: telefon nastavený česky dostane češtinu, každý jiný jazyk angličtinu. Přepnout jde i v aplikaci (*Vzhled* → Barvy, ikona a jazyk → Jazyk) nebo v systémovém nastavení jazyka aplikace.
Texty jsou v `app/src/main/res/values/strings.xml` (angličtina, výchozí) a `values-cs/strings.xml` (čeština), novinky v `CHANGELOG.md` a `CHANGELOG.en.md`.

Živý „ostrůvek“ kolem průstřelu přední kamery. Plynule se přetváří (pružinová animace) mezi stavy:

| Stav | Co ukazuje | Gesta |
|---|---|---|
| **Kroužek** | černý kroužek kolem kamery (volitelně, *Vždy ukazovat kroužek*) | – |
| **Hudba – kompaktní** | obal alba vlevo, vpravo sloupce, vlna, tečky nebo běžící název skladby (na výběr); sloupce volitelně podle skutečné hudby (Android k tomu chce povolení k mikrofonu, nic se nenahrává) | klepnutí / tah dolů = rozbalit, švih doleva/doprava = další/předchozí skladba, podržení = otevřít aplikaci |
| **Hudba – rozbalená** | aplikace, název, interpret, vlnitá časová osa (lze přetáčet), ⏮ ⏯ ⏭ a tlačítka hudební aplikace (třeba náhodně a oblíbit u Spotify); volitelně text písně řádek po řádku ze služby [LRCLIB](https://lrclib.net) (*Vzhled* → Přehrávač hudby) | klepnutí = otevřít aplikaci, tah nahoru nebo dotyk mimo = sbalit |
| **Vzhled přehrávače** | skiny Výchozí, Retro (zelený displej, vizualizér), Kazeta (točící se cívky) a Deska (gramofon); u Výchozího obal kulatý, ve tvaru sušenky nebo květu, pozadí z rozmazaného obalu nebo v jeho barvě a logo aplikace na obalu; vlnitá nebo rovná časová osa, barva podle obalu, tapety, bílá nebo vlastní | *Vzhled* → Přehrávač hudby, tlačítka Ukázat náhled a Obnovit původní vzhled |
| **Oznámení** | ikona/avatar, titulek, text (u chatů poslední zpráva, 2, 3 nebo 5 řádků), náhled poslané fotky, akční tlačítka včetně Odpovědět (otevře okénko na psaní), kdy přišlo („teď“, „před 5 min“, po hodině čas); víc oznámení za sebou ukáže „1 z 3“ a nové oznámení ostrůvek krátce zavlní | klepnutí = otevřít, tah nahoru = zavřít (i všechna čekající), přejetí do strany = odhodit jen tohle a ukázat další, podržení = připnout; v liště oznámení zůstanou, volitelně se odhozené do strany smaže i z ní (4 vteřiny jde vrátit) |
| **Špendlík** | text, odkaz nebo fotka připnutá přes *Sdílet → Připnout do ostrůvku*; v malém ostrůvku červený špendlík a pár slov, po rozbalení celý text nebo náhled fotky; ustoupí hudbě, na zamčené obrazovce se neukazuje | klepnutí = rozbalit (Kopírovat, Otevřít odkaz, Odepnout), klepnutí na rozbalený nebo podržení = celý obsah v okně |
| **Hlasitost** | proužek hlasitosti místo systémového panelu (zapíná se v *Funkce*; ve fotoaparátu, při hovoru a na zamčené obrazovce zůstává systémový) | tažení po proužku = doladit, klepnutí = systémový panel, tah nahoru = zavřít |
| **Příchozí hovor** | volající + červené/zelené tlačítko (CallStyle: Telefon Google, WhatsApp, Signal…) | klepnutí = obrazovka hovoru |
| **Probíhající hovor** | zelené sluchátko + délka hovoru | klepnutí = obrazovka hovoru |
| **Nabíjení** | ⚡ Nabíjení · 85 % s ikonou baterie, po chvíli „Nabito v 15:40“ (když to telefon umí odhadnout) | klepnutí / tah nahoru = zavřít |
| **Dvě aktivity naráz** | když běží dvě věci najednou (hudba a minutka, hovor a navigace…), druhá je malá černá bublina vedle ostrůvku (obal alba, nebo ikona s kroužkem průběhu), nebo se ostrůvek rozdělí: vlevo od kamery hudba nebo hovor, vpravo minutka, navigace nebo stahování; volitelně přednost hudby (*Funkce*) | klepnutí = rozbalit (při rozdělení tu stranu, na kterou klepneš), podržení = otevřít aplikaci |
| **Živé aktivity** | minutka a stopky (odpočet vpravo), navigace (šipka + vzdálenost), stahování a doručení (kroužek průběhu), trénink ve Stravě, Mapy.com, Garminu a dalších (čas vlevo, vzdálenost vpravo, po rozbalení i tempo nebo rychlost); po rozbalení text, průběh a tlačítka aplikace | klepnutí / tah dolů = rozbalit, klepnutí na rozbalenou = otevřít aplikaci, podržení = otevřít aplikaci |
| **Volby aplikací** | každé aplikaci zvlášť: bez oznámení nebo jen bez některých druhů (zprávy ano, reklamy ne), bez hudby a živých aktivit, schovat ostrůvek v ní, vlastní barva (minutka, průběh, lem) a živou aktivitu hned rozbalit | *Funkce* → Aplikace, tlačítko Vyzkoušet |
| **Budík a minutka** | zvonící budík nebo doběhlá minutka rozbalí ostrůvek s tlačítky aplikace Hodiny (Odložit, Vypnout) | tlačítko = odložit / vypnout, klepnutí = otevřít Hodiny, tah nahoru = zmenšit |
| **Události z kalendáře** | pár minut před schůzkou „za 9 min“, pak „Teď“; po rozbalení název, čas a místo, u online schůzky (Meet, Teams, Zoom) tlačítko Připojit (zapíná se v *Funkce*, zeptá se na přístup ke kalendáři) | klepnutí = rozbalit, klepnutí na rozbalenou = otevřít v kalendáři, Skrýt = už neukazovat |
| **Stav ostrůvku** | na Přehledu: od kdy ostrůvek běží, kdy ho systém naposledy ukončil (s důvodem, třeba málo paměti) a za jak dlouho se sám vrátil; Historie za 7 dní; Běh na pozadí bez omezení, když ho systém ukončuje | *Přehled* → Oprávnění, tlačítko Historie |
| **Barvy** | ostrůvek pestrý (každá událost svou barvou), nebo v barvách tapety (varování zůstanou červená, hovor zelený); nastavení světlé, tmavé, nebo podle telefonu, vždy v barvách tapety | *Vzhled* → Barvy, po přepnutí ukázka nabíjení |
| **Vzhled ostrůvku** | zaoblení, rychlost a styl rozbalení (Plynulý, Výchozí, S odskokem), velikost a druh písma, obrys a stín, odezva na dotyk, barva rozbaleného ostrůvku (Černá, Šedá, Podle tapety) a průhlednost; volitelně jiná barva a průhlednost v noci (od kolika do kolika si vybereš) | *Vzhled* → Tvar a pohyb, Písmo, Pozadí a obrys; každá změna se ukáže na ukázkovém oznámení |
| **Ikona a písmo** | ikona aplikace Výchozí, Tmavá, Barevná nebo Prostá; písmo v ostrůvku Výchozí, Úzké, Patkové nebo Strojové | *Vzhled* → Barvy, ikona a jazyk; písmo ve skupině Písmo |
| **Animace lemu** | animovaný okraj kolem ostrůvku při novém oznámení, nabíjení nebo spuštění hudby a další skladbě: Thor (blesk), Neon (pulzující záře), Duha (obíhající barvy), Oheň (plamínky) a Polární záře; u Thora, Neonu a Ohně barva původní, podle tapety nebo jedna ze sedmi vlastních; volitelně i při zvonícím budíku a příchozím hovoru; výchozí je vypnuto | *Vzhled* → Animace lemu, tlačítko Vyzkoušet |
| **Nastavení** | Funkce a Vzhled v menších skupinách (třeba Živé aktivity, Tvar a pohyb, Písmo), sbalená skupina ukáže, co v ní je; hledání nahoře na Přehledu, Funkcích a ve Vzhledu najde volbu podle názvu i popisu, i bez háčků a čárek | klepnutí na skupinu = rozbalit, klepnutí na výsledek hledání = dojet k volbě a zvýraznit ji |
| **Pokročilé (Shizuku)** | volitelné, jen se [Shizuku](https://shizuku.rikka.app/): bez dvojitých oznámení (vypne systémová vyskakovací oznámení; na šířku, kde je ostrůvek schovaný, je po tu dobu vrátí), hlídání služby ostrůvku, schování vybraných ikon stavového řádku, ověřovací kódy (Android 15+ je jinak ostrůvku skryje) a schování ostrůvku při stažené liště oznámení; Shizuku stačí jednou, pak to funguje i po restartu – jen schování při stažené liště potřebuje Shizuku spuštěnou; když Shizuku neběží, ostrůvek to jednou připomene i s tím, co kvůli tomu nefunguje | *Funkce* → úplně dole |
| **Spořič při nabíjení** | telefon na nabíječce zamkneš nebo sám zhasne (i naplocho na stole, pak na šířku; volitelně jen ve stojánku) a ukáže se přes celou obrazovku: hodiny v sedmi vzhledech (jednoduché, digitální déšť, sci-fi panel, digitálky, překlápěcí, ručičky kruh a obdélník přes celý displej) s datem, baterií a dalším budíkem, při hudbě velký přehrávač ve vzhledu ostrůvku (ovládání i bez odemčení); nová oznámení nahoře a dole ikony s počtem, na zamčeném telefonu u zpráv jen „Nová zpráva“, ověřovací kódy nikdy (u každé aplikace jde zvolit celý text, jen že přišlo, nebo nic); v noci tmavě červené a ztlumené, obsah se každou minutu nepatrně posune; přejetí do strany = jiné hodiny, nahoru = odchod; jde vybrat i jako spořič obrazovky Androidu (Nastavení → Displej → Spořič obrazovky → Puntík), pak ho Android při nabíjení spouští sám | *Funkce* → Spořič při nabíjení |
| **Zadní světlo** | jen Pixel 11 Pro, Pro XL a Pro Fold, přes běžící Shizuku: osm diod na zádech bliká s ostrůvkem – oznámení barvou aplikace (jen když telefon nepoužíváš), příchozí hovor zeleně, budík a minutka oranžově, po připojení nabíječky stav baterie; efekt (pulz, kometa, duha), jas, v noci tma; diody svítí jen krátce, jinak je telefon sám zhasne | *Funkce* → Zadní světlo |
| **Sluchátka a Bluetooth** | ikona sluchátek, reproduktoru nebo auta, název a baterie; upozornění na slabou baterii sluchátek (zapíná se v *Funkce*, zeptá se na povolení Bluetooth) | klepnutí / tah nahoru = zavřít |
| **Svítilna** | žlutá ikona + „Zapnuto“, dokud svítí | klepnutí = vypnout |
| **Systémové události** | režim zvonění, Nerušit, režim letadlo, slabá baterie, nabito, odpojení nabíječky, Wi-Fi, VPN, hotspot, instalace a aktualizace aplikací, kamera nebo mikrofon v použití (zelená / oranžová tečka); každou jde zapnout zvlášť | klepnutí / tah nahoru = zavřít |
| **Co hraje kolem tebe** | skladba, kterou Pixel sám rozpoznal z okolí (funkce Co právě hraje); zapíná se v *Funkce* | klepnutí = historie rozpoznaných skladeb, tah nahoru = zavřít |
| **Přehled po odemknutí** | „3 nová oznámení“, od koho, nejbližší schůzka a baterie; volitelně předtím otevírající se zámek | klepnutí = lišta oznámení, tah nahoru = zavřít |
| **Nezhasínat displej** | ☕ s odpočtem; zapíná se dlaždicí v rychlém nastavení (5 min → 15 min → 30 min → 1 h → bez omezení) | klepnutí = vypnout |
| **Přehled dne** | podržením prázdného ostrůvku: velký čas, baterie s odhadem výdrže, celodenní události (narozeniny, svátky, dovolená), osa příštích hodin s puntíky (událost z kalendáře protažená podle délky, budík jako kroužek, půlnoc se jménem dne), tři nejbližší věci a kolik oznámení čeká | klepnutí na událost, budík nebo oznámení = otevřít, tah nahoru nebo klepnutí vedle = zavřít; *Funkce* → Přehled dne, ve výchozím stavu vypnutý |
| **Prázdný ostrůvek** | nic (je neviditelný kolem kamery) | vlastní gesta: klepnutí, dvojité klepnutí, podržení a přejetí dolů, doleva a doprava; akce na výběr (lišta oznámení, rychlé nastavení, svítilna, hudba, snímek obrazovky, zamknout, nezhasínat, přepínání aplikací, fotoaparát, libovolná aplikace) – *Funkce* → Gesta na ostrůvku |

Ostrůvek se sám schová v režimu celé obrazovky (videa, hry; příchozí hovor a zvonící budík ukáže i tam), na šířku,
při vypnutém displeji a volitelně i uvnitř aplikace, ze které obsah pochází. V *Funkce → Aplikace* jde u každé aplikace vypnout
oznámení nebo hudbu a živé aktivity, případně ostrůvek v aplikaci úplně schovat. Respektuje režim Nerušit a tichá oznámení,
na zamčené obrazovce neukazuje obsah oznámení a u živých aktivit (navigace, kalendář…) jen ikonu, čas a průběh.

Nastavení jde zálohovat do souboru (*O aplikaci → Záloha nastavení*), třeba na Disk Google, a na novém telefonu
ho zase načíst. Kalibrace ostrůvku se z jiného modelu nepřebírá.

## Proč to sedí přesně na Pixel 11 Pro

Poloha ani velikost kamery nejsou v kódu natvrdo. Android zná přesný tvar průstřelu
(`DisplayCutout.getCutoutPath()`), aplikace z něj spočítá střed a poloměr kamery a ostrůvek
usadí soustředně kolem ní. Funguje to i po přepnutí rozlišení displeje (Vysoké / Plné).
Pro jemné doladění je v aplikaci záložka **Vzhled → Poloha a velikost** (posun X/Y, okraj kolem kamery, šířka kompaktního režimu; šipkami po jednom pixelu).
Když ostrůvek nesedí nebo něco nefunguje, v záložce **O aplikaci → Diagnostika** je **Nahlásit problém**: otevře hlášení na GitHubu s vyplněnými údaji o telefonu (bez názvů aplikací, hlášení je veřejné).
Na záložce **Přehled** vidíš, co přesně systém nahlásil (střed a průměr kamery v px).

## Instalace přes Obtainium (doporučeno – i aktualizace)

APK se vydává jako příloha [GitHub Releases](https://github.com/tron2005/dynamic-island/releases).
Repozitář je veřejný, takže žádný token ani přihlašování není potřeba:

1. V Obtainiu klepni na **Přidat aplikaci (Add App)**.
2. Do pole URL vlož `https://github.com/tron2005/dynamic-island`.
3. **Přidat** → **Instalovat**.

Každé nové vydání pak Obtainium nabídne jako aktualizaci.

> Pokud máš nainstalovanou starší testovací verzi (podepsanou jiným klíčem), nejdřív ji odinstaluj.

### Samsung

Pokud instalace na Samsungu skončí hláškou, že ji zablokoval **Automatický blokovač** (Auto Blocker),
vypni ho na chvíli v *Nastavení → Zabezpečení a soukromí → Automatický blokovač*, aplikaci nainstaluj
a blokovač zase zapni. Název nabídky se může podle verze One UI mírně lišit.

### Bez Obtainia

- **USB / Wi-Fi ladění (adb):**
  ```bash
  ~/Library/Android/sdk/platform-tools/adb install -r Puntik-v1.40.3.apk
  ```
- **Ručně:** stáhni APK z Releases v telefonu a otevři ho.

> Ruční instalaci z prohlížeče, ze Souborů nebo z chatu může zastavit **Google Play Protect**
> (ochrana před podvody). Blokuje tak každou aplikaci mimo obchod, která chce přístup k oznámením
> a službu přístupnosti, a ostrůvek obojí potřebuje. Aplikaci to nevadí, je řádně podepsaná.
> Přes **Obtainium** nebo adb instalace projde, proto je Obtainium doporučená cesta
> (vyzkoušeno na Samsungu Galaxy S26, prosinec 2026).

## Zapnutí (jednorázově)

Při prvním spuštění tě vším provede **průvodce** (znovu ho spustíš v záložce *O aplikaci*). Ručně:

1. Otevři aplikaci **Puntík** → záložka **Přehled** → **1 · Služba přístupnosti** → *Zapnout*.
2. **2 · Přístup k oznámením** → *Zapnout* (hudba, oznámení a hovory).
   Na Samsungu a dalších telefonech mimo Pixel ještě **3 · Běh na pozadí** → *Povolit*, aby telefon ostrůvek neuspal.
3. Pokud Android hlásí **„Omezené nastavení“** (u aplikací mimo Google Play je to normální):
   zkus nastavení jednou zapnout, pak *Informace o aplikaci* → **⋮** vpravo nahoře →
   **Povolit omezená nastavení** a zapni je znovu.
4. V části **Vyzkoušet** si proklikej Oznámení / Hudbu / Hovor / Nabíjení.

### Volitelné: ostrůvek místo systémových bublin

Důležitá oznámení Android navíc zobrazuje jako vyskakovací bublinu nahoře, takže je uvidíš dvakrát
(ostrůvek je nad ní). Pokud chceš, aby oznámení ukazoval jen ostrůvek, vypni systémové bubliny:

```bash
~/Library/Android/sdk/platform-tools/adb shell settings put global heads_up_notifications_enabled 0
```

Vrácení zpět: stejný příkaz s `1` na konci.

## Odinstalace

Když používáš *Pokročilé (Shizuku)*, vypni nejdřív ostrůvek hlavním vypínačem na **Přehledu** a teprve pak aplikaci
odinstaluj. Vrátí se tím systémová vyskakovací oznámení a schované ikony stavového řádku. Android je po odinstalaci sám
nevrátí; vyskakovací oznámení pak zapne příkaz výše s `1` na konci, ikony
`adb shell settings delete secure icon_blacklist` (vrátí i ikony schované jinak, třeba Tunerem).

## Sestavení ze zdrojáků

Projekt nepotřebuje Android Studio ani žádné knihovny, jen Android SDK (platforma 34) a JDK 17:

```bash
./gradlew assembleDebug
```

APK vznikne v `app/build/outputs/apk/debug/app-debug.apk`.

## Vydání nové verze

1. V `app/build.gradle` zvyš `versionCode` (o 1) a `versionName` (např. `1.0.1`).
2. Do [CHANGELOG.md](CHANGELOG.md) přidej nahoru sekci `## <versionName> — datum` s odrážkami novinek (z ní vznikne popis vydání i seznam v aplikaci)
   a stejnou sekci anglicky do [CHANGELOG.en.md](CHANGELOG.en.md) (záložky: Overview, Features, Look, About). Bez obou `release.sh` skončí.
3. Spusť `./release.sh` – sestaví podepsané APK, vytvoří tag `v<versionName>` a GitHub Release s APK
   (potřebuje přihlášené [GitHub CLI](https://cli.github.com) – na tomhle Macu je v `~/.local/bin/gh`).

Podpisový klíč je v `signing/` a **není v gitu**. Zálohuj si celou složku `signing/` (např. do správce hesel) –
bez ní už nepůjde vydat aktualizaci, kterou by telefon nainstaloval přes stávající verzi.

## Použitý cizí kód a ikony

| Co | K čemu | Licence |
|---|---|---|
| [Shizuku API](https://github.com/RikkaApps/Shizuku-API) (RikkaW) | volitelné funkce v *Pokročilé (Shizuku)* a zadní světlo | [MIT](app/src/main/res/raw/license_shizuku.txt) |
| [Material Icons](https://github.com/google/material-design-icons) (Google) | část ikon v aplikaci | [Apache 2.0](app/src/main/res/raw/license_material_icons.txt) |

Oba texty jsou i v aplikaci: *O aplikaci* → Licence použitého kódu.

## Jak to funguje

- `IslandService` – služba přístupnosti; jen ta smí přidat okno `TYPE_ACCESSIBILITY_OVERLAY`, které kreslí přes
  stavový řádek a výřez kamery. Skládá stav z hudby, oznámení, hovorů a nabíjení. Obsah obrazovky nečte
  (`canRetrieveWindowContent=false`), sleduje jen, která aplikace je v popředí.
- `BubbleView` – bublina s druhou aktivitou ve vlastním malém okně vedle ostrůvku (obsah ostrůvku se ořezává jeho tvarem).
- `ServiceLog` – stav služby: vlastní záznam spuštění a vypnutí plus důvody ukončení procesu, které si pamatuje Android (`getHistoricalProcessExitReasons`).
- `Palette` – barvy ostrůvku: pestré, nebo odstíny tapety (Material You) místo modré, zelené, oranžové, žluté a fialové.
- `IslandView` – černá pilulka s pružinovou animací, ořez obsahu tvarem ostrůvku, odhalení obsahu s rozmazáním.
  Okno má v klidu přesně velikost ostrůvku, takže zbytek stavového řádku zůstává normálně ovladatelný.
- `MediaTracker` – `MediaSessionManager`: vybírá právě hrající relaci, barvu ekvalizéru bere z obalu alba.
- `NotificationListener` – oznámení, MessagingStyle (poslední zpráva a odesílatel), CallStyle (hovory).
- `Cutout` – detekce polohy a velikosti kamery.
- `Groups`, `SettingsSearch` – sbalitelné skupiny v nastavení a hledání: řádky, které vytvoří `Rows`, nesou značku,
  podle které je hledání najde, skupinu otevře a k řádku dojede.
- `FrameClock` – společné tempo (25 snímků za sekundu) pro animace, které v ostrůvku běží stále; všechny se
  kreslí v jednom snímku a při zhasnutém displeji se zastaví.
- `ShadeWatcher` – stažená lišta oznámení (Pokročilé): přes Shizuku čte ze systémového deníku jen záznam, které okno
  dostalo vstup („NotificationShade“), nic dalšího.
- `Reminder` – hláška v ostrůvku, že něco přestalo fungovat: řekne to jednou a jen na odemčeném telefonu mimo video
  a hovor. `ShizukuReminder` hlídá, jestli běží Shizuku, když ji něco zapnutého potřebuje; `PermissionReminder`
  povolení, která ostrůvek měl a přišel o ně.
- `Sport` – vzdálenost a tempo z textu oznámení sportovních aplikací při záznamu tréninku.
- `StandbyActivity` – spořič při nabíjení: okno přes zamčenou obrazovku (`showWhenLocked`, `turnScreenOn`), které
  otevře služba ostrůvku po zhasnutí, po připojení nabíječky nebo když se spustí spořič obrazovky. Android ale
  spořič obrazovky drží navrch, proto ho okno při otevření ukončí rozsvícením displeje (`ACQUIRE_CAUSES_WAKEUP`,
  jinak by po konci spořiče displej zhasl) – funguje i na hodiny Pixelu při slabém světle;
  služba přístupnosti smí otevřít okno i z pozadí, Shizuku není potřeba. Poloha (stojí / naplocho / displejem
  dolů) z krátkého čtení akcelerometru; naplocho se okno otočí na šířku. Hodiny kreslí `StandbyClock` (sedm
  vzhledů), hudbu `StandbyPlayer` ve skinu přehrávače ostrůvku; noc = jeden červený barevný filtr přes celé okno.
  Zkouška bez odemykání: `adb shell dumpsys activity service cz.dynamicisland/.IslandService
  standby|standby-test|standby-check|standby-tilt|standby-close|standby-style-N|standby-land[-clock|-skin-N]|standby-port[-clock|-skin-N]|standby-night[-clock]`,
  s koncovkou `-locked` jako na zamčeném telefonu; ukázková oznámení `standby-notif-N` (0 zpráva, 1 e-mail,
  2 zpravodajství, 3 ověřovací kód, 4 ostatní), `standby-notif-all` a `standby-notif-clear`. Pravidla soukromí
  oznámení jsou v `StandbyNotifs`.
- `StandbyDream` – ostrůvek jako spořič obrazovky Androidu (`DreamService`): hodiny `StandbyClock` ve zvoleném
  vzhledu, v noci červené; při nabíjení přes něj služba hned otevře `StandbyActivity` a spořič obrazovky skončí.
  Tlačítko Nastavení v systému vede přes alias `DreamSettings` rovnou na kartu spořiče. Náhled bez rootu
  (stejně jako tlačítko Náhled v nastavení): `adb shell service call dreams 6 i32 0 i32 1 s16 cz.dynamicisland
  s16 cz.dynamicisland.StandbyDream` (6 = `testDream` v Androidu 17), konec `service call dreams 2`.
- `HiLight` – zadní světlo Pixelu 11 Pro: přes Shizuku otevře u systémové služby světel (`lights`) sezení jen na
  dobu efektu, posílá barvy osmi diod 25× za sekundu a pak sezení zase pustí; oznámení hlídají, aby světlo
  nesvítilo víc než 3 minuty z 10. Zkouška bez odemykání: `adb shell dumpsys activity service
  cz.dynamicisland/.IslandService hilight [pulse|comet|rainbow|battery|call|off]`.
- Soukromí na zamčeném telefonu: `adb shell dumpsys activity service cz.dynamicisland/.IslandService live-test`
  ukáže na 20 s aktivitu jako od cizí aplikace; zamčený telefon z ní smí ukázat jen ikonu (`text aktivity=false`).
- `AudioViz` – volitelný vizualizér: síla pásem zvuku, který telefon přehrává (`Visualizer` na výstupu), nic se nenahrává.
- `data_extraction_rules.xml` – co nejde do zálohy telefonu na Googlu: připnutý text a fotka a stav tohohle telefonu
  (co ostrůvek v systému schoval nebo vypnul, naposledy viděné aplikace, záznam služby).
- `Lyrics` – volitelné texty písní z [LRCLIB](https://lrclib.net): stahují se až při rozbalení přehrávače a posílá se
  jen název písničky, interpret a délka. Je to jediná věc, kvůli které má aplikace přístup k internetu.
