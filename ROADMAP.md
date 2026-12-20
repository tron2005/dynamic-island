# Plán funkcí

Přidáváme postupně, po jedné nebo dvou funkcích na verzi. Hotové věci se přesunou do [CHANGELOG.md](CHANGELOG.md).

## Další na řadě (navržené pořadí)

1. **Průvodce prvním spuštěním**: oprávnění (přístupnost, oznámení) a kalibrace kolem kamery krok za krokem, místo jedné dlouhé obrazovky nastavení.
2. **Zvýraznění novinek po aktualizaci**: při prvním otevření nové verze okno „Co je nového“ s novinkami z CHANGELOG.md a odkazem na nové přepínače.
3. **Sluchátka a Bluetooth**: po připojení název zařízení a stav baterie. Potřebuje oprávnění Bluetooth.
4. **Výběr aplikací**: které aplikace smí do ostrůvku (oznámení i živé aktivity) a které ne.
5. **Budík a kalendář**: zvonící budík s tlačítky Odložit a Vypnout, blížící se událost z kalendáře.
6. **Volitelná integrace Shizuku**: jen pro toho, kdo ji chce. Základní verze funguje beze změny i bez Shizuku.
   - Pokud je Shizuku nainstalovaná a spuštěná, odemkne se v nastavení sekce **Pokročilé (Shizuku)**. Bez ní sekce jen krátce vysvětlí, k čemu Shizuku je a kde ji získat.
   - Hlavní funkce: vypnout systémová vyskakovací oznámení, aby se nové oznámení neukazovalo dvakrát (systém + ostrůvek). Při vypnutí ostrůvku nebo této volby se systémová oznámení zase zapnou.
   - Přes Shizuku si aplikace jednou povolí změnu systémových nastavení. Pak volba funguje i bez běžící Shizuku a po restartu telefonu.
   - Navíc: znovu zapnout službu přístupnosti, kdyby ji systém sám vypnul.
   - Technicky: knihovna Shizuku API, první cizí knihovna v projektu.

## Další nápady

- Ostrůvek na zamčené obrazovce (hudba, minutka, navigace).
- Hotspot, Wi-Fi, nahrávání obrazovky, kamera nebo mikrofon v použití.
- Krátká animace zámku po odemknutí telefonu.
- Nabíjení: odhad času do plného nabití.
- Dvě aktivity naráz: druhá jako malá bublina vedle ostrůvku.
- Odpověď na zprávu přímo z ostrůvku.
- Texty písní (potřebuje internet a externí službu s texty).
- Vzhled: barva a průhlednost, rychlost animací, velikost písma.
- Anglický překlad.
- Záloha a obnova nastavení.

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
