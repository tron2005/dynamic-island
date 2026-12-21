# Plán funkcí

Přidáváme postupně, po jedné nebo dvou funkcích na verzi. Hotové věci se přesunou do [CHANGELOG.md](CHANGELOG.md).

## Další na řadě (navržené pořadí)

1. **Pixel 8 až 10 a Samsung Galaxy S22 až S26**: přednastavení pro jednotlivé modely a návody pro Samsung, podrobně v části [Rozšíření na další telefony](#rozšíření-na-další-telefony).
2. **Výběr aplikací**: které aplikace smí do ostrůvku (oznámení i živé aktivity) a které ne. U každé aplikace navíc volba „rozbalit oznámení hned“ a vlastní barva. A seznam aplikací, ve kterých se ostrůvek úplně schová.
3. **Budík a kalendář**: zvonící budík s tlačítky Odložit a Vypnout, blížící se událost z kalendáře. U schůzky s odkazem na hovor (Meet, Teams, Zoom) tlačítko Připojit.
4. **Volitelná integrace Shizuku**: jen pro toho, kdo ji chce. Základní verze funguje beze změny i bez Shizuku.
   - **Jak to uvidí uživatel**: v nastavení jedna sekce **Pokročilé (Shizuku)**, úplně dole, aby nepletla běžné uživatele.
     - Nahoře hlavní přepínač **Používat Shizuku** s krátkým vysvětlením jednou větou: „Shizuku dovolí ostrůvku pár věcí navíc, které Android běžným aplikacím nedovolí.“
     - Pod ním jasný stav s jedním tlačítkem, které vede k dalšímu kroku:
       - „Shizuku není nainstalovaná“ → tlačítko **Jak ji získat** (krátký návod a odkaz).
       - „Shizuku neběží“ → tlačítko **Otevřít Shizuku**.
       - „Shizuku nepovolila přístup“ → tlačítko **Povolit** (vyvolá dotaz Shizuku).
       - „Připraveno ✓“ → žádné tlačítko.
     - Funkce, které jdou jen se Shizuku, jsou až pod tímto stavem a každá má štítek **se Shizuku**. Dokud není „Připraveno ✓“, jsou zašedlé a pod nimi je napsané proč, takže nikdo nezapne něco, co nemůže fungovat.
     - Když uživatel vypne hlavní přepínač, všechno, co Shizuku v systému změnila, se vrátí zpátky (například systémová vyskakovací oznámení se zase zapnou).
     - Funkce, které po prvním povolení fungují i bez běžící Shizuku, to mají napsané u sebe („funguje i po restartu“), aby uživatel nemusel Shizuku pořád spouštět.
   - Hlavní funkce: vypnout systémová vyskakovací oznámení, aby se nové oznámení neukazovalo dvakrát (systém + ostrůvek). Při vypnutí ostrůvku nebo této volby se systémová oznámení zase zapnou.
   - Přes Shizuku si aplikace jednou povolí změnu systémových nastavení. Pak volba funguje i bez běžící Shizuku a po restartu telefonu.
   - Navíc: znovu zapnout službu přístupnosti, kdyby ji systém sám vypnul.
   - Navíc: ověřovací kódy v oznámeních. Android 15 a novější je aplikacím jako ostrůvek skrývá, ale přes Shizuku si to ostrůvek jednou povolí (stejný povel, jaký se používá pro KDE Connect nebo Propojení s telefonem). Pak ukáže celý kód s tlačítkem Kopírovat.
   - Navíc: skrýt ikony stavového řádku, které ostrůvek zakrývá. Je potřeba vyzkoušet, nemusí fungovat na každé verzi Androidu.
   - Technicky: knihovna Shizuku API, první cizí knihovna v projektu.

## Další nápady

Rozdělené podle toho, kolik dají práce. Část vznikla jako inspirace z aplikací Shima, dynamicSpot, Essentials a Material Capsule (prosinec 2026). Bereme od nich jen nápady na funkce, vzhled a ovládání děláme po svém.

### Malé (dvě až tři do jedné verze)

- **Hotspot** jako systémová událost (ostatní události přibyly ve verzi 1.3.0).
- **Kamera nebo mikrofon v použití**: malá barevná tečka na kraji ostrůvku.
- **Schovat při stažené liště oznámení**, aby ostrůvek nepřekážel.
- **Krátké zavlnění** ostrůvku, když přijde upozornění a ostrůvek už něco ukazuje.
- **Oznámení s ověřovacím kódem**: Android kód aplikacím jako ostrůvek skryje, takže bez Shizuku místo prázdného textu ukážeme jen „Přišel ověřovací kód“.
- **Animace zámku** po odemknutí telefonu.
- **Vysvětlení před službou přístupnosti**: krátké okno, co aplikace s oprávněním dělá a co ne (nic neukládá, nic neposílá). Hodí se i pro Google Play.
- **Tipy na Přehledu**: karta s jednou radou, kterou jde zavřít, třeba „Podrž oznámení v ostrůvku a připneš ho“. Gesta lidé sami neobjeví.
- **Vibrace podrobněji**: síla a u čeho ostrůvek vibruje.
- **Ikona aplikace a písmo na výběr.**

### Střední

- **Gesta podle sebe**: klepnutí, dvojité klepnutí, dlouhý stisk a přejetí doleva, doprava a dolů. Ke každému jde vybrat akci: otevřít aplikaci, pauza, další skladba, svítilna, snímek obrazovky, stáhnout lištu oznámení, zamknout telefon, nezhasínat displej. Systémové akce umíme díky službě přístupnosti bez dalších oprávnění.
- **Tlačítka hudební aplikace** v rozbaleném přehrávači: oblíbit, náhodně, opakovat, podle toho, co aplikace nabízí.
- **Vzhled přehrávače podle sebe**, s živým náhledem v nastavení:
  - Tvar obalu alba: kruh, zaoblený čtverec, „sušenka“ nebo květ. Volitelně se kruh při přehrávání pomalu otáčí jako deska.
  - Malé logo hudební aplikace v rohu obalu, zapnout nebo vypnout.
  - Pozadí rozbaleného přehrávače: černé, rozmazaný obal alba, nebo přechod v barvě obalu.
  - Vizualizér: sloupce, vlna, tečky, nebo vypnutý. Normálně jen animace v rytmu přehrávání. Skutečný vizualizér, který reaguje na hudbu, by byl volitelný a potřebuje oprávnění k mikrofonu (Android to tak vyžaduje, i když se nic nenahrává). Na Pixelu je potřeba vyzkoušet, jestli dostane zvuk.
  - Časová osa: vlnitá, nebo rovná.
  - Barvy: podle obalu alba, podle tapety, nebo vlastní.
  - Co je vidět v malém ostrůvku: obal a vizualizér, nebo obal a běžící název skladby.
- **Hlasitost v ostrůvku**: ostrůvek si přes službu přístupnosti vezme tlačítka hlasitosti a místo systémového panelu ukáže vlastní proužek. Jde bez Shizuku, bude to volitelné a je potřeba vyzkoušet.
- **Víc oznámení za sebou**: počítadlo „+2“ a přejetím na další oznámení.
- **Obrázky v oznámeních** a nastavitelný počet řádků textu.
- **Vzhled**: záře v barvě obalu alba kolem rozbaleného ostrůvku, průhlednost, obrys, stín, zaoblení, rychlost animací, velikost písma.
  - Barva a průhlednost zvlášť ve dne a v noci, jemný efekt při dotyku.
  - Animace: styl rozbalení a odskok, s živým náhledem.
- **Barvy nastavení podle tapety** (Material You), světlý a tmavý režim.
- **Stav služby**: kdy systém ostrůvek ukončil a kdy se sám vrátil, plus tlačítko na vypnutí úspory baterie pro ostrůvek.
- **Záloha a obnova nastavení** do souboru.
- **Anglický překlad.**

### Větší

- **Dvě aktivity naráz**: druhá jako malá bublina vedle ostrůvku, nebo každá z jedné strany kamery.
- **Přehled po odemknutí**: na chvíli ukáže zmeškané zprávy, nejbližší událost z kalendáře a baterii.
- **Ostrůvek na zamčené obrazovce** (hudba, minutka, navigace).
- **Odpověď na zprávu** přímo z ostrůvku.
- **Texty písní** (potřebuje internet a externí službu s texty).
- **Poznámky z ostrůvku**: rychle napsat poznámku nebo nahrát hlas. Nejdřív rozmyslet, jestli to do ostrůvku patří.

### Propojení s jinými aplikacemi

- **Co hraje kolem tebe**: když Pixel sám pozná písničku z okolí (funkce Co právě hraje), ostrůvek ji na chvíli ukáže. Pixel musí mít zapnutá oznámení o rozpoznané hudbě. Na telefonu ověřit, z které aplikace oznámení chodí.
- **Připnout do ostrůvku přes Sdílet**: z libovolné aplikace přes tlačítko Sdílet pošleš text, odkaz nebo fotku a ostrůvek si ji drží jako malý špendlík. Klepnutím se ukáže, dalším zkopíruje. Hodí se na číslo parkovacího místa, adresu nebo nákupní seznam.
- **AirSync s Macem**: připojení k Macu jako malá bublina. Záleží na tom, co AirSync ukazuje ve svém oznámení.
- **Sportovní aplikace** (Strava, Garmin a další): pokud mají v oznámení běžící čas, ukážou se už teď jako živá aktivita. Případně doplnit vzdálenost a tempo z textu oznámení.

### Co nepůjde nebo se nevyplatí

- **Odsouvání hodin a ikon stavového řádku do stran**: nejde ani se Shizuku, potřeboval by root. Šlo by jen překrýt skutečné hodiny vlastními, ale to je křehké a nevyplatí se. Skrytí ikon je v plánu Shizuku.
- **Jas v ostrůvku**: jas se mění ve stažené liště, kde ostrůvek stejně není vidět.
- **Propojení s Taskerem a podobnými aplikacemi**: rozhodnuto, že ne.

## Rozšíření na další telefony

### První krok: Pixel 8, 9, 10 a Samsung Galaxy S22 až S26

Všechny tyto telefony mají kulatý průstřel kamery uprostřed nahoře jako Pixel 11 Pro a mají Android 14 nebo novější (Samsung S22 po aktualizacích). Ostrůvek čte polohu a velikost kamery ze systému, takže by na nich měl sedět už teď, a kde ne, pomůže kalibrace. Cílem je, aby seděl hned po instalaci a nic se nemuselo ladit.

- **Modely**: Pixel 8, 9 a 10 včetně Pro, Pro XL a levnějších „a“ verzí. Samsung Galaxy S22, S23, S24, S25 a S26 ve všech verzích (základní, Plus, Ultra, FE, Edge). Nejnovější je teď řada S26. Až vyjde S27, přidá se stejným postupem.
- **Hotovo ve verzi 1.6.0**: aplikace telefon rozpozná a ukáže, jestli je vyzkoušený. Na telefonech jiných výrobců než Google nabídne běh na pozadí bez omezení. V Diagnostice jdou údaje o telefonu zkopírovat nebo poslat.
- **Přednastavení podle modelu**: na skutečném telefonu ověřit, jestli systém hlásí přesný tvar průstřelu. Samsung někdy hlásí větší oblast, než je samotná kamera, a ostrůvek by pak byl zbytečně velký. Pro takové modely přidáme přednastavení (posun a velikost), které se použije samo podle modelu. Ruční kalibrace pak zůstane jen na jemné doladění a tlačítko Obnovit výchozí vrátí přednastavení pro daný telefon.
- **Seznam vyzkoušených telefonů**: po každém ověřeném modelu ho přidat do seznamu, aby u něj aplikace psala „vyzkoušeno ✓“. U řady S26 zatím neumíme z kódu modelu poznat Plus a Ultra, doplnit podle skutečného telefonu.
- **Samsung a One UI**, návody v aplikaci se ukážou jen na Samsungu:
  - Ověřit, jestli stačí běh na pozadí bez omezení, nebo je potřeba aplikaci dát i mezi ty, které se nikdy neuspávají.
  - Ověřit, kde je na Samsungu povolení „Omezené nastavení“, a případně upravit návod v průvodci.
  - Automatický blokovač (Auto Blocker) může bránit instalaci mimo obchod; návod je v README, ověřit ho na telefonu.
  - Samsung má vlastní vyskakovací oznámení a osvětlení okrajů, takže se oznámení může ukázat dvakrát. Popsat, jak je vypnout, později i jedním přepínačem přes Shizuku.
  - Ověřit skrytí na celé obrazovce, výšku stavového řádku a zamčenou obrazovku, One UI se v tom může chovat jinak než Pixel.
  - Na Samsungu není písmo Google Sans, ostrůvek použije systémové. Zkontrolovat, že se texty vejdou.
- **Pomoc od uživatelů**: kdo má jiný telefon, pošle údaje o telefonu z Diagnostiky v hlášení chyby a z nich doplníme přednastavení.
- **Testování**: emulátor umí jen obecný průstřel, přesnou polohu kamery ověří jen skutečný telefon. Pixely i Samsungy proto hlavně s pomocí uživatelů.

### Později

- Snížit minimum z Androidu 14 na Android 12.
- Další tvary výřezu: kamera v rohu, dvojitý průstřel, zářez nebo kapka, telefony bez výřezu.
- Skládací telefony, tablety, režim na šířku.
- Návody pro Xiaomi, OnePlus a další, kde úspora baterie vypíná služby na pozadí.

## Google Play (zatím jen jako možnost)

- Vývojářský účet Google Play: jednorázově 25 USD a ověření totožnosti. Nový osobní účet musí před zveřejněním 14 dní testovat s nejméně 12 testery.
- Cílit na Android 16 (API 36), povinné pro nové aplikace a aktualizace od 31. 8. 2026.
- Vlastní název: „Dynamic Island“ je název funkce Applu a v obchodě by mohl narazit.
- Formulář ke službě přístupnosti, výrazné upozornění v aplikaci, zásady ochrany soukromí a formulář o datech.
- Nahradit oprávnění k seznamu všech aplikací užším dotazem jen na plochu.
- Formát AAB a podpis přes Play App Signing se stávajícím klíčem, aby šly aktualizace dál i přes Obtainium.

## Instalace mimo Google Play

Google zavádí ověřování vývojářů i pro aplikace instalované mimo Play. Od 30. 9. 2026 platí v Brazílii, Indonésii, Singapuru a Thajsku, celosvětově se plánuje na rok 2027. Pro jednotlivce existuje bezplatný účet s omezenou distribucí. Bez ověření půjde aplikace instalovat složitějším postupem s čekáním a instalace přes ADB zůstává bez omezení. Až se to bude týkat Česka, rozhodneme, jestli účet založit.
