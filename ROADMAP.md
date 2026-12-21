# Plán funkcí

Přidáváme postupně, po jedné nebo dvou funkcích na verzi. Hotové věci se přesunou do [CHANGELOG.md](CHANGELOG.md).

## Další na řadě (navržené pořadí)

1. **Průvodce prvním spuštěním**: oprávnění (přístupnost, oznámení) a kalibrace kolem kamery krok za krokem, místo jedné dlouhé obrazovky nastavení.
2. **Zvýraznění novinek po aktualizaci**: při prvním otevření nové verze okno „Co je nového“ s novinkami z CHANGELOG.md a odkazem na nové přepínače.
3. **Sluchátka a Bluetooth**: po připojení název zařízení a stav baterie. Potřebuje oprávnění Bluetooth.
4. **Výběr aplikací**: které aplikace smí do ostrůvku (oznámení i živé aktivity) a které ne. U každé aplikace navíc volba „rozbalit oznámení hned“ a vlastní barva.
5. **Budík a kalendář**: zvonící budík s tlačítky Odložit a Vypnout, blížící se událost z kalendáře. U schůzky s odkazem na hovor (Meet, Teams, Zoom) tlačítko Připojit.
6. **Volitelná integrace Shizuku**: jen pro toho, kdo ji chce. Základní verze funguje beze změny i bez Shizuku.
   - Pokud je Shizuku nainstalovaná a spuštěná, odemkne se v nastavení sekce **Pokročilé (Shizuku)**. Bez ní sekce jen krátce vysvětlí, k čemu Shizuku je a kde ji získat.
   - Hlavní funkce: vypnout systémová vyskakovací oznámení, aby se nové oznámení neukazovalo dvakrát (systém + ostrůvek). Při vypnutí ostrůvku nebo této volby se systémová oznámení zase zapnou.
   - Přes Shizuku si aplikace jednou povolí změnu systémových nastavení. Pak volba funguje i bez běžící Shizuku a po restartu telefonu.
   - Navíc: znovu zapnout službu přístupnosti, kdyby ji systém sám vypnul.
   - Navíc: ověřovací kódy v oznámeních. Android 15 a novější je aplikacím jako ostrůvek skrývá, ale přes Shizuku si to ostrůvek jednou povolí (stejný povel, jaký se používá pro KDE Connect nebo Propojení s telefonem). Pak ukáže celý kód s tlačítkem Kopírovat.
   - Navíc: skrýt ikony stavového řádku, které ostrůvek zakrývá. Je potřeba vyzkoušet, nemusí fungovat na každé verzi Androidu.
   - Technicky: knihovna Shizuku API, první cizí knihovna v projektu.

## Další nápady

Rozdělené podle toho, kolik dají práce. Část vznikla jako inspirace z aplikací Shima, dynamicSpot a Essentials (prosinec 2026). Bereme od nich jen nápady na funkce, vzhled a ovládání děláme po svém.

### Malé (dvě až tři do jedné verze)

- **Další systémové události**, každá s vlastním přepínačem: Wi-Fi připojeno a odpojeno, režim letadlo, hotspot, VPN, Nerušit zapnuto a vypnuto, baterie nabitá, nabíječka odpojena.
- **Hotová instalace nebo aktualizace aplikace**: hodí se k aktualizacím přes Obtainium.
- **Kamera nebo mikrofon v použití**: malá barevná tečka na kraji ostrůvku.
- **Nezhasínat displej**: ostrůvek drží displej rozsvícený a ukazuje odpočet (5, 15, 30 minut nebo do vypnutí).
- **Kdy ukazovat**: jen po odemknutí, nebo i na zamčené obrazovce.
- **Respektovat Nerušit**: oznámení, která systém v režimu Nerušit ztiší, se neukážou ani v ostrůvku.
- **Schovat při stažené liště oznámení**, aby ostrůvek nepřekážel.
- **Krátké zavlnění** ostrůvku, když přijde upozornění a ostrůvek už něco ukazuje.
- **Jak dlouho zůstane rozbalený**: nastavitelné, včetně „dokud ho nezavřu“.
- **Oznámení s ověřovacím kódem**: Android kód aplikacím jako ostrůvek skryje, takže bez Shizuku místo prázdného textu ukážeme jen „Přišel ověřovací kód“.
- **Nabíjení**: odhad času do plného nabití.
- **Animace zámku** po odemknutí telefonu.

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

- Snížit minimum z Androidu 14 na Android 12.
- Další tvary výřezu: kamera v rohu, dvojitý průstřel, zářez nebo kapka, telefony bez výřezu.
- Skládací telefony, tablety, režim na šířku.
- Návody pro Samsung, Xiaomi, OnePlus a další, kde úspora baterie vypíná služby na pozadí.

## Google Play (zatím jen jako možnost)

- Vývojářský účet Google Play: jednorázově 25 USD a ověření totožnosti. Nový osobní účet musí před zveřejněním 14 dní testovat s nejméně 12 testery.
- Cílit na Android 16 (API 36), povinné pro nové aplikace a aktualizace od 31. 8. 2026.
- Vlastní název: „Dynamic Island“ je název funkce Applu a v obchodě by mohl narazit.
- Formulář ke službě přístupnosti, výrazné upozornění v aplikaci, zásady ochrany soukromí a formulář o datech.
- Nahradit oprávnění k seznamu všech aplikací užším dotazem jen na plochu.
- Formát AAB a podpis přes Play App Signing se stávajícím klíčem, aby šly aktualizace dál i přes Obtainium.

## Instalace mimo Google Play

Google zavádí ověřování vývojářů i pro aplikace instalované mimo Play. Od 30. 9. 2026 platí v Brazílii, Indonésii, Singapuru a Thajsku, celosvětově se plánuje na rok 2027. Pro jednotlivce existuje bezplatný účet s omezenou distribucí. Bez ověření půjde aplikace instalovat složitějším postupem s čekáním a instalace přes ADB zůstává bez omezení. Až se to bude týkat Česka, rozhodneme, jestli účet založit.
