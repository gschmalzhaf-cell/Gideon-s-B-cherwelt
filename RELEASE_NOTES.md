## Gideon's Bücherwelt v2.0.0 – Editorial GUI-Update, Tiefenstatistik 2.0 & Multi-Quellen-Buchrecherche

### 🎨 Nano Banana 3 Editorial GUI-Update (Startseite & Design-System)
- **7 maßgeschneiderte Illustrationen (Light & Dark Mode)**: Neue, leichtgewichtige WebP-Artworks für Startseite, Statistikseite, leere Regale, Lese-DNA-Exlibris und Buchrecherche – abgestimmt auf das warme Pergament-/Espresso-Theme (`LocalIsDarkTheme` folgt automatisch der App-Einstellung).
- **Startseite (`Bibliothek`) komplett überarbeitet**:
  - Atmosphärischer **Editorial Hero-Banner** mit Playfair-Display-Typografie, Leser-Archetyp, Schnellaktionen und interaktiven **Live-Bibliotheks-Pulse-Pills** (*Gelesen · Aktuell · SuB · editierbares Jahresziel*).
  - Neues **„Aktuell am Lesen“-Spotlight** mit animiertem Fortschrittsbalken, Ein-Tipp-Buttons (**+10 S. / +25 S.**) und interaktivem **Schnell-Fortschritt-Dialog** (Slider, Seiteneingabe, „Als gelesen markieren“).
  - **Raster- & Listenansicht** umschaltbar (gespeichert), verfeinerte Such- & Smart-Filter-Leiste, überarbeitete `BookCard`/`BookListCard` mit Cover-Fortschrittsbalken, Reihen- & KI-Fit-Badges sowie polierte Bottom-Navigation mit sanftem Tab-Übergang.

### 📊 Gehaltvolle Statistik 2.0 („Lese-Chronik & Lese-DNA“)
- **Interaktiver Zeitraum-Filter**: Umschalten zwischen **Alle Zeit**, **Aktuelles Jahr** und **Vorjahr** inkl. Vorjahresvergleich (YoY) direkt unter dem neuen Statistik-Hero-Banner.
- **Lese-Tempo & Rhythmus**: Seiten/Tag, Ø & Median-Lesedauer pro Buch, schnellstes vs. langsamstes Buch, 12-Monats-Verlauf (Bücher & Seiten mit Tipp-Inspektion und YoY-Linie), bester Lesemonat, Wochentags- & Jahreszeiten-Muster, Monats-Streaks sowie Konsistenz-Score (0–100).
- **Lese-DNA & Geschmacks-Kalibrierung**: Bewertungs-Histogramm (5★–1★), 5★- & Abbruch-Quote, Kritiker-Profil, **Genre-Qualität-vs.-Quantität-Matrix** (meistgelesenes Genre & „Sweet-Spot“-Genre), **Trope-Affinität** (4★+-Favoriten vs. Enttäuschungen) und Spice-Bewertungs-Korrelation.
- **Buchlängen-Profil & Komfortzone**: Verteilung & Ø-Bewertung für Kurz (<250 S.), Mittel (250–450 S.), Lang (450–650 S.) und Episch (650+ S.) plus kürzestes & längstes Buch.
- **SuB-Gesundheit & Prognose**: Ungelesene Seiten & Lesestunden, tempo-basierte **SuB-Reichweiten-Prognose**, älteste „Staubfänger“, Zuwachs-vs.-Abschluss-Bilanz und Übersicht laufender Bücher.
- **Reihen- & Autoren-Tiefe**: Reihen-Abschlussquote, offene Reihen mit nächstem Band & Lücken-Warnung, Autoren-Bestenliste und Treue-Index.
- **Persönliche Erkenntnisse & Meilensteine**: Datengestützte Lese-Insights, **Bücherturm in Metern**, Klassiker-Äquivalent, 5★-Schatzkammer und **7 neue Jetpack-Compose-Canvas-Diagramme**.

### 🧠 Buchrecherche & App-Intelligenz 3.0
- **Multi-Quellen-Tiefenrecherche**: Parallele Abfrage & intelligente, vertrauensbewertete Zusammenführung (`MetadataFusion`) aus **Deutscher Nationalbibliothek (DNB MARC21 + Inhaltstext)**, **Wikidata & Wikipedia (DE/EN)**, **Open Library (Editions + Works)**, **Apple Books (DE/US)**, **Google Books**, **Goodreads** sowie **schema.org/Book** (CAPTCHA-frei).
- **Präzisere Buchdaten ohne Verwechslungen**: Priorität für deutsche Klappentexte, **Band-Verwechslungsschutz** (Band 2 überschreibt nicht Band 1), realistische Seiten-/Jahr-Validierung, erweiterte Reihen-/Band-Erkennung (inkl. DNB-Format, römische Ziffern & Wortzahlen) sowie normalisierte deutsche Genres/Subgenres.
- **Faktenbasierte KI- & Offline-Anreicherung**: Deterministische Erkennung aller **72 Tropes**, Genres, Stimmungen & Pacing plus faktenbasierte **KI-Tiefenrecherche** (speist reale Katalog-/Wikidata-Fakten in das LLM, damit fehlende Punkte ohne Halluzination ergänzt werden).
- **Transparente Recherche-UX**: Neue **„Weitere Punkte recherchieren“-Karte** in Buchdetails und beim Hinzufügen – zeigt fehlende Felder, Fortschritt, gefundene Quellen und neu ergänzte Angaben, schützt eigene Einträge standardmäßig und warnt bei **Reihenlücken** (*„Band X fehlt in deiner Bibliothek!“*).
- **Schlauere Offline-Suche & SuB-Empfehlungen**: Exakte Seitenzahl-Filter (`unter 300 seiten`, `zwischen 200 und 400`), Negationen (`kein romance`, `ohne fantasy`), Reihen-/Einzelband-Intents sowie erklärbare **„Als Nächstes lesen“-Empfehlungen**.

### 🧪 Qualität & Tests
- Neue pure-JVM **JUnit-4-Testsuite (20 Tests)** für Statistik-Engine, Reihen-/Band-Erkennung, Metadaten-Fusion, Genre-/Trope-Ableitung und Smart-Suche – automatisch ausgeführt in der CI-Pipeline.

---

## Gideon's Bücherwelt v1.8.1 – ASIN-Suche & KI-Buchdaten korrigiert (Bugfix-Release)

### 🔢 ASIN-Suche liefert endlich das richtige Buch
- **Reihenfolge & Verifikation korrigiert**: Vorher lieferte die *Volltextsuche* (Open Library/Google Books nach „B0…“) zuerst beliebige Fehltreffer. Jetzt zuerst die präzisen Quellen: **Open Library `id_amazon:`-Feld → Amazon-Produktseite `/dp/ASIN` (weiterhin strikt CAPTCHA-frei) → Audnex** (Hörbücher); Google Books/Open Library Volltext nur noch, wenn der Treffer die **ASIN tatsächlich referenziert** (`id_amazon` / `industryIdentifiers`). Goodreads-Autovervollständigung flog aus dem ASIN-Pfad (reiner Rauschforscher).
- **Klassifikation verschärft**: ASIN nur noch bei echtem Muster `B0…` (10 Stellen) – beliebige Wörter (z. B. „BIBLIOTHEK“) werden nicht mehr als ASIN fehlinterpretiert. ISBN-10-Kandidaten nur mit **gültiger Prüfziffer**. Amazon-Links mit `/gp/aw/d/…` werden jetzt erkannt.

### 🤖 KI-Vervollständigung: weniger falsch, weniger lückenhaft
- **Prompt verschärft**: KI darf keine ISBN/ASIN erfinden, Fakten (Verlag, Jahr, Seiten, Sprache) nur bei 100 % Sicherheit, „found: false“ bei Unsicherheit – falsche Daten sind schlimmer als fehlende.
- **Katalog hat Vorrang**: Beim Merge gewinnt der Online-Katalog (Titel, Autor:in, Klappentext, Genre, Verlag, Jahr, Seiten, Sprache, Cover) vor KI-Schätzungen; die KI füllt nur noch Lücken (Tropes, Spice, Reihe/Universum, Klappentext wenn Katalog keinen hat). Katalog-Lookup läuft jetzt **immer** (auch bei ASIN-Eingabe über `fetchByIdentifier`).
- **ISBN-Feld bleibt sauber**: Eine ASIN/Goodreads-ID landet nicht mehr als „ISBN“ im Buch.

---

## Gideon's Bücherwelt v1.8.0 – Lesefortschritt, neue Statistiken & Performance

### 📖 Lesefortschritt pro Buch (Room v4 → v5)
- Auf der Buchdetailseite gibt es jetzt einen **Lesefortschritt** (Slider „Seite X von Y (%)“, bzw. −10/+10/+50 ohne Seitenzahl). Statuswechsel setzen automatisch **Start- (`startedReadingAt`) und Fertig-Zeitpunkt (`finishedAt`)**; bei 100 % wird das Fertig-Datum gesetzt.

### 📊 Neue Statistik-Sektionen („Lese-Chronik & Exlibris“)
- **Lese-Chronik & Lesefortschritt**: gelesen pro Jahr, Ø Lesedauer pro Buch, gelesene Seiten gesamt, Lesepult-Fortschritt
- **Status-Übersicht**, **Erscheinungsjahre (Dekaden)**, **Sprachen**, **„Neu im Regal“ pro Monat** (aus Erfassungsdatum)
- **Bewertungs-Histogramm (1–5 ★)**, **Ø Spice & Ø Seiten pro Genre**, **Stimmungsprofil** (Top-Stimmungen & Pacing, lokal erkannt)
- **Datenqualität**: Bücher ohne Cover/Seitenzahl/Bewertung/Genre/Klappentext – inkl. Tipp zur Auto-Anreicherung

### ⚡ Performance
- `distinctUntilChanged()` auf den Room-Flows (`observeBooks`, `observeAll`) – keine unnötigen Recompositionen mehr bei jedem DB-Update
- Bibliotheks-Filter als `derivedStateOf` mit Feld-Tracking (kein Neu-Rechnen bei jedem Enrichment-Tick) + memoizierter Profil-Fit-Score
- `LazyVerticalGrid`: `contentType` für Full-Span-Items & Bücher + `Modifier.animateItem()` für flüssige Änderungen

---

## Gideon's Bücherwelt v1.7.4 – Cover-Scan mit Internet-Recherche als Fallback

### 🌐 Neu: Websuche, wenn das Cover nicht erkannt wird
- Wird ein Buch beim Cover-Scan weder per **KI (LLM)** noch per **OCR + Katalog** (Google Books / Open Library / DNB) gefunden, startet die App automatisch eine **Internet-Recherche**: Die auf dem Cover erkannten Texte werden über die offene Websuche (DuckDuckGo/Bing, ohne API-Key) gesucht und die Top-Treffer – z. B. **Autor:innen-Seite, Verlag oder Buchhandlung** – werden analysiert. Titel, Autor:in, ISBN, Cover und Erscheinungsjahr werden aus den Seiten-Metadaten übernommen und anschließend gegen die Kataloge aufgelöst. Jedes Buch ist irgendwo auffindbar.
- Im Dialog „Cover scannen“ wird der Ablauf erklärt, und während der Erkennung zeigt die App den aktuellen Schritt an (KI-Analyse → OCR → Kataloge → Internet-Recherche).

---

## Gideon's Bücherwelt v1.7.3 – Bibliothek: Intelligentere Suche & intuitiveres Filtern

### 🔎 Mehr-Begriff-Suche (UND-Verknüpfung)
- Die normale Suche im Bibliothek-Reiter versteht jetzt **mehrere Begriffe** (per Leerzeichen getrennt, z. B. `sanderson stormlight`): Ein Buch erscheint nur, wenn **jeder** Begriff in Titel, Autor:in, Reihe, Universum, Genre, Trope, Notizen, Beschreibung oder ISBN vorkommt. ISBN-Suche funktioniert weiterhin – auch pro Begriff und als komplette ISBN mit Leerzeichen.

### ↩️ Filter schneller zurücksetzen
- Sobald Suche oder ein Filter aktiv ist, erscheint in der Filter-Leiste ein **„Zurücksetzen“-Chip** – ein Tipp genügt, um Suche, alle Filter und die Sortierung zurückzusetzen.
- Auch im „Keine Bücher gefunden“-Hinweis gibt es jetzt einen Button **„Suche & Filter zurücksetzen“** (setzt zusätzlich eine aktive Smart-Suche zurück).

### ⌨️ Smart-Suche per Tastatur starten
- Im Smart-&-KI-Suchfeld startet die **Suchtaste (IME „Suchen“)** der Tastatur die Suche direkt – der Griff zum Lupen-Button ist optional.

### 🧠 Neuer Smart-Suche-Intent „unbewertet“
- Fragen wie „unbewertet“, „ohne Bewertung“ oder „noch nicht bewertet“ finden jetzt gezielt Bücher **ohne Sterne-Bewertung** – inkl. neuem Preset-Chip „❓ Unbewertet“.

---

## Gideon's Bücherwelt v1.7.2 – Bibliothek: Suchfelder scrollen mit dem Regal

### ✨ Verbesserung
- **Suchfelder mitscrollen lassen**: Auf dem Reiter *Bibliothek* werden die beiden Suchfelder oben (Titel/Autor:in/ISBN-Suche und Smart- & KI-Suche inklusive Filter-Chips, Smart-Presets und Fortschrittsanzeige) nicht mehr fest am oberen Rand gehalten. Beim Hochscrollen der Bücher schieben sie sich jetzt gemeinsam mit dem Bücherregal nach oben – so bleibt mehr Platz für die Bücher im Blick.

---

## Gideon's Bücherwelt v1.7.1 – Zuverlässiger ISBN-Scan & ISBN-Suche (Bugfix-Release)

### 🔧 Behobene Ursachen bei ISBN-Scan & manueller ISBN-Eingabe
- **Kein Abbruch mehr bei einzelnen API-Timeouts**: Bisher brach die gesamte ISBN-Suche mit einem Fehler ab, sobald *eine einzelne* Quelle (z. B. Open Library oder DNB) kurzzeitig nicht erreichbar war. Jetzt werden alle Quellen unabhängig voneinander abgefragt – nur wenn wirklich keine Verbindung besteht, erscheint ein Netzwerkfehler.
- **Korrekte ISBN-10 ↔ ISBN-13 Umrechnung** (`isbnVariants`): Fehlerhafte Prüfziffern-Berechnung bei der Umwandlung von ISBN-10 in ISBN-13 behoben.
- **Bindestriche, Präfixe & Barcode-Zusätze** (`normalizeIsbn` & `BarcodeScannerScreen`):
  - Erkennt nun zuverlässig ISBNs mit Bindestrichen/Gedankenstrichen, vorangestellten Präfixen wie `ISBN-13: 978-…` / `ISBN-10: …` sowie **EAN-13-Barcodes mit 2- oder 5-stelligem Preis-Zusatz**.
  - Der Kamera-Barcode-Scanner filtert nun gezielt nach gültigen ISBN-Barcodes (`978`/`979` bzw. ISBN-10), damit kleine Neben-Barcodes (z. B. Preis- oder Verlags-Codes auf der Rückseite) den Scan nicht mehr kapern.
- **Erweiterte Katalog-Fallbacks für ISBNs**:
  - Ergänzt Google Books (`isbn:` + Volltext-Fallback), Open Library und Deutsche Nationalbibliothek (DNB) nun zusätzlich um **Apple Books (iTunes ISBN Lookup)**, **Goodreads**, **Amazon-Metadaten (ISBN-10, CAPTCHA-frei)** sowie optionalen **KI-Fallback** bei hinterlegtem LLM-Key.
