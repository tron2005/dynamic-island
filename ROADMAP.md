# Plán funkcí

Přidáváme postupně, po jedné nebo dvou funkcích na verzi. Hotové věci se přesunou do [CHANGELOG.md](CHANGELOG.md).

## Další na řadě (navržené pořadí)

1. **Průvodce prvním spuštěním**: oprávnění (přístupnost, oznámení) a kalibrace kolem kamery krok za krokem, místo jedné dlouhé obrazovky nastavení.
2. **Zvýraznění novinek po aktualizaci**: při prvním otevření nové verze okno „Co je nového“ s novinkami z CHANGELOG.md a odkazem na nové přepínače.
3. **Sluchátka a Bluetooth**: po připojení název zařízení a stav baterie. Potřebuje oprávnění Bluetooth.
4. **Výběr aplikací**: které aplikace smí do ostrůvku (oznámení i živé aktivity) a které ne. U každé aplikace navíc volba „rozbalit oznámení hned“ a vlastní barva.
5. **Budík a kalendář**: zvonící budík s tlačítky Odložit a Vypnout, blížící se událost z kalendáře.
6. **Volitelná integrace Shizuku**: jen pro toho, kdo ji chce. Základní verze funguje beze změny i bez Shizuku.
   - Pokud je Shizuku nainstalovaná a spuštěná, odemkne se v nastavení sekce **Pokročilé (Shizuku)**. Bez ní sekce jen krátce vysvětlí, k čemu Shizuku je a kde ji získat.
   - Hlavní funkce: vypnout systémová vyskakovací oznámení, aby se nové oznámení neukazovalo dvakrát (systém + ostrůvek). Při vypnutí ostrůvku nebo této volby se systémová oznámení zase zapnou.
   - Přes Shizuku si aplikace jednou povolí změnu systémových nastavení. Pak volba funguje i bez běžící Shizuku a po restartu telefonu.
   - Navíc: znovu zapnout službu přístupnosti, kdyby ji systém sám vypnul.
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
- **Oznámení s ověřovacím kódem**: Android kód aplikacím jako ostrůvek skryje, takže místo prázdného textu ukážeme jen „Přišel ověřovací kód“.
- **Nabíjení**: odhad času do plného nabití.
- **Animace zámku** po odemknutí telefonu.

### Střední

- **Gesta podle sebe**: klepnutí, dvojité klepnutí, dlouhý stisk a přejetí doleva, doprava a dolů. Ke každému jde vybrat akci: otevřít aplikaci, pauza, další skladba, svítilna, snímek obrazovky, stáhnout lištu oznámení, zamknout telefon, nezhasínat displej. Systémové akce umíme díky službě přístupnosti bez dalších oprávnění.
- **Tlačítka hudební aplikace** v rozbaleném přehrávači: oblíbit, náhodně, opakovat, podle toho, co aplikace nabízí.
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
- **Propojení s Taskerem a Automate**: vlastní text a ikona v ostrůvku z automatizací.
- **Texty písní** (potřebuje internet a externí službu s texty).

### Co nepůjde nebo se nevyplatí

- **Kopírování ověřovacích kódů z oznámení**: Android 15 a novější kódy aplikacím jako ostrůvek skrývá.
- **Skutečný hudební vizualizér**: potřeboval by oprávnění k mikrofonu, zůstaneme u animace.
- **Hlasitost a jas v ostrůvku**: systém ukazuje vlastní panel, takže by to bylo dvakrát.
- **Odsouvání hodin a ikon stavového řádku**: bez systémového přístupu nejde. Skrytí ikon je v plánu Shizuku.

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
