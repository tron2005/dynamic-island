# Plán funkcí

Přidáváme postupně, po jedné nebo dvou funkcích na verzi. Hotové věci se přesunou do [CHANGELOG.md](CHANGELOG.md).

## Další na řadě (navržené pořadí)

1. **Pixel 8 až 10 a Samsung Galaxy S22 až S26**: přednastavení pro jednotlivé modely a návody pro Samsung, podrobně v části [Rozšíření na další telefony](#rozšíření-na-další-telefony).

## Další nápady

Rozdělené podle toho, kolik dají práce. Část vznikla jako inspirace z aplikací Shima, dynamicSpot, Essentials a Material Capsule (prosinec 2026). Bereme od nich jen nápady na funkce, vzhled a ovládání děláme po svém.

### Větší

- **Zadní světlo HiLight (Pixel 11 Pro, Pro XL a Pro Fold)**: ostrůvek „na zádech“. Když telefon leží displejem dolů nebo má zhasnutý displej, zadní světlo krátce ukáže to, co by ukázal ostrůvek, ve stejných barvách. Nápad uživatele (23. 12. 2026), zatím jen promyšlený:
  - *Co by ukazovalo*: příchozí hovor (zelené pulzování po dobu zvonění), nové oznámení (krátké rozsvícení v barvě aplikace podle Voleb aplikací), doběhlá minutka nebo budík, připojení nabíječky (stav baterie jako počet rozsvícených diod z osmi), dokončené stahování nebo doručení.
  - *Jak*: přes Shizuku jako aplikace HiLight Studio. Systémová služba světel (`lights`) na Pixelu ukazuje 8 diod (id 1–8) a otevřít ji smí jen shell. Shizuku proto musí běžet, stejně jako u schování při stažené liště.
  - *Omezení*: světlo samo zhasne, když svítilo víc než polovinu posledních 10 minut. Proto jen krátké signály, žádné trvalé svícení ani vizualizér. Kvůli tomu i nízký jas, v noci a při Nerušit nic.
  - *Soužití s HiLight Studio*: ostrůvek by si světlo bral s nízkou prioritou, takže jiná aplikace má přednost. Když je HiLight Studio nainstalované, upozorní, ať se nekryjí stejné události.
  - *Nastavení*: v Pokročilém (Shizuku), po instalaci vypnuté, s tlačítkem Vyzkoušet. Na jiných telefonech se vůbec neukáže.
  - *Riziko*: rozhraní není veřejné a Google ho může v aktualizaci změnit, ověřit jde jen na Pixelu 11 Pro.

- **Poznámky z ostrůvku**: rychle napsat poznámku nebo nahrát hlas. Nejdřív rozmyslet, jestli to do ostrůvku patří.

### Propojení s jinými aplikacemi

- **AirSync s Macem**: připojení k Macu jako malá bublina. Záleží na tom, co AirSync ukazuje ve svém oznámení.

### Co nepůjde nebo se nevyplatí

- **Odsouvání hodin a ikon stavového řádku do stran**: nejde ani se Shizuku, potřeboval by root. Šlo by jen překrýt skutečné hodiny vlastními, ale to je křehké a nevyplatí se. Schovat vybrané ikony umí od verze 1.28.0 Pokročilé (Shizuku).
- **Jas v ostrůvku**: jas se mění ve stažené liště, kde ostrůvek stejně není vidět.
- **Propojení s Taskerem a podobnými aplikacemi**: rozhodnuto, že ne.

## Rozšíření na další telefony

### První krok: Pixel 8, 9, 10 a Samsung Galaxy S22 až S26

Všechny tyto telefony mají kulatý průstřel kamery uprostřed nahoře jako Pixel 11 Pro a mají Android 14 nebo novější (Samsung S22 po aktualizacích). Ostrůvek čte polohu a velikost kamery ze systému, takže by na nich měl sedět už teď, a kde ne, pomůže kalibrace. Cílem je, aby seděl hned po instalaci a nic se nemuselo ladit.

- **Modely**: Pixel 8, 9 a 10 včetně Pro, Pro XL a levnějších „a“ verzí. Samsung Galaxy S22, S23, S24, S25 a S26 ve všech verzích (základní, Plus, Ultra, FE, Edge). Nejnovější je teď řada S26. Až vyjde S27, přidá se stejným postupem.
- **Hotovo ve verzi 1.6.0**: aplikace telefon rozpozná a ukáže, jestli je vyzkoušený. Na telefonech jiných výrobců než Google nabídne běh na pozadí bez omezení. V Diagnostice jdou údaje o telefonu zkopírovat nebo poslat.
- **Přednastavení podle modelu**: na skutečném telefonu ověřit, jestli systém hlásí přesný tvar průstřelu. Samsung někdy hlásí větší oblast, než je samotná kamera, a ostrůvek by pak byl zbytečně velký. Pro takové modely přidáme přednastavení (posun a velikost), které se použije samo podle modelu. Ruční kalibrace pak zůstane jen na jemné doladění a tlačítko Obnovit výchozí vrátí přednastavení pro daný telefon.
- **Seznam vyzkoušených telefonů**: po každém ověřeném modelu ho přidat do seznamu, aby u něj aplikace psala „vyzkoušeno ✓“. Zatím Pixel 11 Pro a Galaxy S26 (SM-S942, ve verzi 1.22.1 s opravou polohy kamery o čtvrtinu průměru nahoru). U S26+ (S947) a S26 Ultra (S948) ověřit, jestli potřebují stejnou opravu.
- **Samsung a One UI**, návody v aplikaci se ukážou jen na Samsungu:
  - Ověřit, jestli stačí běh na pozadí bez omezení, nebo je potřeba aplikaci dát i mezi ty, které se nikdy neuspávají.
  - Ověřit, kde je na Samsungu povolení „Omezené nastavení“, a případně upravit návod v průvodci.
  - Automatický blokovač (Auto Blocker) může bránit instalaci mimo obchod; návod je v README, ověřit ho na telefonu.
  - Samsung má vlastní vyskakovací oznámení a osvětlení okrajů, takže se oznámení může ukázat dvakrát. Popsat, jak je vypnout, později i jedním přepínačem přes Shizuku.
  - Ověřit skrytí na celé obrazovce, výšku stavového řádku a zamčenou obrazovku, One UI se v tom může chovat jinak než Pixel.
  - Na Samsungu není písmo Google Sans, ostrůvek použije systémové. V nastavení se od verze 1.22.1 dlouhé slovo v tlačítku zmenší místo rozdělení; zkontrolovat ještě texty v ostrůvku.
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
