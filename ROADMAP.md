# Plán funkcí

Přidáváme postupně, po jedné nebo dvou funkcích na verzi. Hotové věci se přesunou do [CHANGELOG.md](CHANGELOG.md).

## Další na řadě, seřazeno podle důležitosti

Podle prohlídky celé aplikace 1. 1. 2027 (verze 1.43.1). Aplikace je v pořádku: nepadá, na pozadí skoro nebere baterii a texty v češtině i angličtině si odpovídají. Tohle stojí za opravu nebo doplnění.

### 1. Nejdřív

1. **Vyzkoušet verze 1.41.0 až 1.44.0 i jinde**: na Galaxy S26, v angličtině, oznámení na šířku ve skutečné navigaci v autě a klid u skutečného videa a hry (zatím jen se zkušební aplikací), klepnutí na skutečnou událost a budík v Přehledu dne, vypnutý druh oznámení na spořiči a u skutečných chatů, čas oznámení po hodině.
2. **Ověření vývojáře u Googlu**: během roku 2027 se má týkat i aplikací stažených mimo obchod, a to i aktualizací. Podrobně v části [Instalace mimo Google Play](#instalace-mimo-google-play).

### 2. Brzy

3. **Shizuku neběží: ostrůvek to řekne sám.** Po restartu telefonu, nebo když Shizuku přestane běžet, dnes potichu zhasne zadní světlo a přestane schovávání při stažené liště. Dozvíš se to jen v nastavení.
    - Ostrůvek na chvíli ukáže „Shizuku neběží“ a co kvůli tomu nefunguje. Klepnutím se Shizuku otevře.
    - Jen u toho, kdo ji má nainstalovanou, v Puntíku zapnutou a používá něco, co ji potřebuje běžící. Ostatní funkce (bez dvojitých oznámení, schované ikony, hlídání ostrůvku) jedou i bez ní a zpráva by jen mátla.
    - Po restartu počkat pár minut, Shizuku se umí spustit sama. Připomenout jednou po každém restartu nebo výpadku, s možností „Už nepřipomínat“.
4. **Shizuku v průvodci**: průvodce o ní zatím nemluví a v nastavení chybí, co to vlastně je.
    - Kdo ji v telefonu má, dostane v průvodci krok navíc: co Shizuku je, co s ní Puntík umí navíc, že bez ní funguje všechno ostatní, a dvě tlačítka, Zapnout a Teď ne.
    - Kdo ji nemá, uvidí jen řádek na konci průvodce s odkazem „Co je Shizuku“, ať to nováčka nezdržuje.
    - Stejné vysvětlení přidat do Pokročilého a u každé funkce napsat, jestli stačí Shizuku jednou, nebo musí běžet pořád.
5. **Chybějící povolení: ostrůvek to řekne sám.** Když Android vezme Puntíku přístup k oznámením, zmizí hudba, hovory i zprávy a dozvíš se to jen v nastavení. Použít stejnou zprávu jako u Shizuku, klepnutí otevře správné místo v nastavení telefonu.
6. **Celodenní události v Přehledu dne**: narozeniny, svátky a dovolená v něm chybí a klidně napíše, že nic nečeká. Přidat je jako řádek pod datum.
7. **Skrytá aktivita po restartu služby**: průběh, který má v Androidu nastavenou nejnižší důležitost, se v ostrůvku běžně neukáže, ale po restartu služby ano. Malá oprava (při novém načtení se důležitost nekontroluje).
8. **Vypnuté Hovory nebo Budík spolu s Bez dvojitých oznámení**: hovor ani budík pak na odemčeném telefonu neukáže ostrůvek ani systém, telefon jen zvoní. Buď je ostrůvek v tom případě ukáže i tak, nebo na to volba upozorní.
9. **Automatické zkoušky**: zatím se všechno zkouší ručně na telefonu. Začít tím, co se snadno rozbije: druhy oznámení, fronta oznámení, přednost aktivit, záloha. Pak je spouštět na GitHubu při každé změně.

### 3. Nové funkce (navržené pořadí)

Část vznikla jako inspirace z aplikací Shima, dynamicSpot, Essentials a Material Capsule. Bereme od nich jen nápady na funkce, vzhled a ovládání děláme po svém.

10. **Výběr výstupu zvuku** – první z nových funkcí: tlačítko v rozbaleném přehrávači, které přepne mezi reproduktorem, sluchátky a dalšími zařízeními. Android má na přepínání vlastní okno a Pixel ho umí otevřít na povel; nejdřív vyzkoušet, jestli to dovolí i ostrůvku. Pak ověřit na Samsungu, a kde to nepůjde, tlačítko neukazovat.
11. **Vypnout druh oznámení přímo z ostrůvku**: u podrženého oznámení nabídnout „Tenhle druh už neukazovat“. Teď je to v nastavení na čtyři klepnutí.
12. **Několik minutek najednou** z Hodin od Googlu.
13. **Nahrávání obrazovky** jako živá aktivita.
14. **Spořič při nabíjení – další stránky přejetím**: živé aktivity (minutka, navigace, trénink, doručení), nejbližší událost z kalendáře, hudba ve skinu Deska nebo Kazeta, text písně. Na Galaxy S26 ještě ověřit, jestli jde vybrat jako spořič obrazovky (One UI ho má schovaný jinde).
15. **Pixel 8 až 10 a Samsung Galaxy S22 až S26**: přednastavení pro jednotlivé modely a návody pro Samsung, podrobně v části [Rozšíření na další telefony](#rozšíření-na-další-telefony). Čeká na to, až bude některý po ruce.
16. **AirSync s Macem**: připojení k Macu jako malá bublina. Záleží na tom, co AirSync ukazuje ve svém oznámení.
17. **Poznámky z ostrůvku**: rychle napsat poznámku nebo nahrát hlas. Nejdřív rozmyslet, jestli to do ostrůvku patří.

### 4. Drobnosti, až bude čas

18. **Čtečka obrazovky a největší písmo**: vyzkoušet ostrůvek s TalkBackem a s největším písmem, zatím neověřeno.
19. **Rozšířená ochrana v Androidu 17**: kdo ji zapne, tomu Android podle dostupných zpráv zablokuje aplikace, které používají službu přístupnosti k něčemu jinému, tedy i Puntík. Ověřit a napsat to do návodu a do Stavu ostrůvku.
20. **Zadní světlo a Android 18**: na neověřené verzi Androidu se samo vypne. Před přechodem Pixelu na Android 18 ho vyzkoušet a povolit.
21. **Načítání Přehledu dne na pozadí**: teď zabere odhadem pár desítek milisekund v hlavním vlákně, okem to vidět není. S plným kalendářem by mohlo být.
22. **Rozdělit službu ostrůvku v kódu**: jeden soubor má přes 3 700 řádků. Uživatel nic nepozná, ale další změny budou bezpečnější. Až po automatických zkouškách.

## Co nepůjde nebo se nevyplatí

- **Odsouvání hodin a ikon stavového řádku do stran**: nejde ani se Shizuku, potřeboval by root. Šlo by jen překrýt skutečné hodiny vlastními, ale to je křehké a nevyplatí se. Schovat vybrané ikony umí od verze 1.28.0 Pokročilé (Shizuku).
- **Jas v ostrůvku**: jas se mění ve stažené liště, kde ostrůvek stejně není vidět.
- **Propojení s Taskerem a podobnými aplikacemi**: rozhodnuto, že ne.

## Rozšíření na další telefony

### První krok: Pixel 8, 9, 10 a Samsung Galaxy S22 až S26

Všechny tyto telefony mají kulatý průstřel kamery uprostřed nahoře jako Pixel 11 Pro a mají Android 14 nebo novější (Samsung S22 po aktualizacích). Ostrůvek čte polohu a velikost kamery ze systému, takže by na nich měl sedět už teď, a kde ne, pomůže kalibrace. Cílem je, aby seděl hned po instalaci a nic se nemuselo ladit.

- **Modely**: Pixel 8, 9 a 10 včetně Pro, Pro XL a levnějších „a“ verzí. Samsung Galaxy S22, S23, S24, S25 a S26 ve všech verzích (základní, Plus, Ultra, FE, Edge). Nejnovější je teď řada S26. Až vyjde S27, přidá se stejným postupem.
- **Hotovo ve verzi 1.6.0**: aplikace telefon rozpozná a ukáže, jestli je vyzkoušený. Na telefonech jiných výrobců než Google nabídne běh na pozadí bez omezení. V Diagnostice jdou údaje o telefonu zkopírovat nebo poslat.
- **Přednastavení podle modelu**: na skutečném telefonu ověřit, jestli systém hlásí přesný tvar průstřelu. Samsung někdy hlásí větší oblast, než je samotná kamera, a ostrůvek by pak byl zbytečně velký. Pro takové modely přidáme přednastavení (posun a velikost), které se použije samo podle modelu. Ruční kalibrace pak zůstane jen na jemné doladění a tlačítko Obnovit výchozí vrátí přednastavení pro daný telefon.
- **Seznam vyzkoušených telefonů**: po každém ověřeném modelu ho přidat do seznamu, aby u něj aplikace psala „vyzkoušeno ✓“. Zatím Pixel 11 Pro a Galaxy S26 (SM-S942, ve verzi 1.22.1 s opravou polohy kamery o čtvrtinu průměru nahoru; ve verzi 1.38.1 tam funguje i spořič při nabíjení). U S26+ (S947) a S26 Ultra (S948) ověřit, jestli potřebují stejnou opravu.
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
- Vlastní název: hotovo, od 1.40.3 *Puntík* (anglicky *Puntik*). „Dynamic Island“ je registrovaná známka Applu.
- Před zveřejněním rozhodnout o označení `cz.dynamicisland`: je vidět v adrese v obchodě a pak už změnit nejde. Nové označení
  znamená pro telefon novou aplikaci (nastavení přenese záloha, oprávnění je nutné povolit znovu).
- Formulář ke službě přístupnosti, výrazné upozornění v aplikaci, zásady ochrany soukromí a formulář o datech.
- Nahradit oprávnění k seznamu všech aplikací užším dotazem jen na plochu.
- Formát AAB a podpis přes Play App Signing se stávajícím klíčem, aby šly aktualizace dál i přes Obtainium.

## Instalace mimo Google Play

Google zavádí ověřování vývojářů i pro aplikace instalované mimo Play (podle stránek Googlu k 1. 1. 2027).

- **Kdy**: od 30. 9. 2026 platí pro vybrané obchody v Brazílii, Indonésii, Singapuru a Thajsku. Od ledna 2027 se postupně, během několika měsíců, rozšiřuje na všechny země a všechny zdroje instalace.
- **Co se stane bez ověření**: neověřené aplikace nepůjde obyčejně nainstalovat ani aktualizovat. Uživatel si to může v telefonu povolit, nastavení je jednorázové a čeká se na něj jeden den. Instalace přes ADB zůstává bez omezení.
- **Účet zdarma (do 50 zařízení) se pro Puntík nehodí**: přijme jen označení aplikace, které na Androidu ještě nikdy nebylo, a každý telefon se musí povolit zvlášť.
- **Plný účet**: jednorázově 25 USD a ověření totožnosti. Účet Google Play Console stojí stejně a jde přes něj spravovat i aplikace šířené mimo Play, takže se hodí, kdyby se někdy vydávalo i v obchodě Play.
- **Postup**: založit účet, zapsat `cz.dynamicisland` a otisk podpisového klíče. Stávající instalace a aktualizace pak půjdou dál přes Obtainium.
