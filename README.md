# Fiskeexperten – kombinerat

Fångstdagbok på kartan med AI-analys av fiskebilder. Detta repo kombinerar funktionaliteten från
**min-fangstdagbok** (inloggning, fångstdagbok med karta, CRUD för fångster, PostGIS-positioner)
med techstacken från **anteman-fiskexperten** (Thymeleaf, Spring Security +
OAuth2 Client, Session JDBC, Lombok, Docker Compose med PostGIS). *OBS: Byggt och testat med Java 25
på detta system (anteman anger Java 27).*

## Kör igång

Krav: Java 21+, Maven, Docker (för PostGIS via Docker Compose).

```sh
# Starta PostGIS-databasen. Inte "app" – den skulle ta port 8080.
docker compose up -d postgis

# Första gången: skapa .env med lösenord, S3/Garage, demokonton och Gemini-nyckel
cp .env.example .env

# Bygg och kör
./mvnw spring-boot:run
```

- `spring.docker.compose.enabled=false`, så PostGIS startas med kommandot ovan.
  Vill du köra hela appen i Docker: `docker compose up -d` (då körs appen i containern `app`).
- PostGIS nås på port **15432** på datorn (inte 5432), så att den inte krockar med en lokalt installerad PostgreSQL.
- `.env` läses automatiskt (både från IntelliJ och `./mvnw`) och finns i `.gitignore`.
  Riktiga miljövariabler vinner över värdena i `.env`.
- Demokonton är avstängda som standard. Fyll i båda i `.env`, med ett eget lösenord:
  `FISKEEXPERTEN_DEMO_EMAIL=demo@fiskeexperten.se` och `FISKEEXPERTEN_DEMO_LOSENORD=<eget lösenord>`.
  Då skapas **demo@fiskeexperten.se** med fyra exempelfångster och **granne@fiskeexperten.se** (samma lösenord)
  med fångster vid Mälaren och Vättern. Annars skapar du konton på `/registrera`.
- Öppna http://localhost:8080


## Artförslag med Gemini

Applikationen använder Spring AI och Google Gemini för att identifiera
fiskarter utifrån uppladdade bilder.

AI-funktionen är valfri och avstängd som standard. Applikationen kan
användas utan API-nyckel genom att ange fiskarten manuellt.

### Skaffa en Gemini API-nyckel

1. Gå till [Google AI Studio](https://aistudio.google.com/apikey).
2. Logga in med ditt Google-konto.
3. Klicka på **Create API key**.
4. Välj ett befintligt projekt eller skapa ett nytt.
5. Kopiera API-nyckeln.

### Aktivera Gemini med Docker Compose

1. Kopiera `.env.example` till `.env` i projektets rotmapp.
2. Ange din personliga API-nyckel i `.env`:

```env
SPRING_AI_MODEL_CHAT=google-genai
GEMINI_API_KEY=din_api_nyckel
```

3. Starta hela applikationen med Docker Compose:

```bash
docker compose up --build -d
```

4. Öppna http://localhost:8080

Docker Compose läser miljövariablerna från `.env` och skickar
dem vidare till Spring Boot-containern.

Om du ändrar API-nyckeln i `.env` medan applikationen körs,
kontrollera att ingen gammal API-nyckel finns kvar som
miljövariabel i terminalen. Miljövariabler i terminalen har
företräde framför värden i `.env`.

Ta vid behov bort den gamla miljövariabeln.

**Windows (PowerShell)**

```powershell
Remove-Item Env:GEMINI_API_KEY -ErrorAction SilentlyContinue
```

**macOS/Linux (Bash)**

```bash
unset GEMINI_API_KEY
```

Återskapa sedan appcontainern.

```bash
docker compose up -d --force-recreate app
```

### Aktivera Gemini i IntelliJ

Ange följande under **Run → Edit Configurations → Environment variables**:

- `SPRING_AI_MODEL_CHAT=google-genai`
- `GEMINI_API_KEY=din_api_nyckel`

Starta sedan om applikationen. Fältet Active profiles kan lämnas tomt.

### Användning

1. Logga in och öppna kartan.
2. Klicka på **Ny fångst**.
3. Ladda upp en bild på fisken.
4. Klicka på **Föreslå art**.
5. Kontrollera artförslaget innan du sparar fångsten.

När du klickar på **Föreslå art** skickas den valda bilden
till Google Gemini för analys.

### Säkerhet

- API-nyckeln är personlig och ska aldrig delas eller committas.
- `.env` är exkluderad från Git och Dockers byggkontext.
- `.env.example` innehåller endast en konfigurationsmall.

## Andras fångster på kartan

Alla fångster syns för andra, alltid anonymt. Zoomar man in på kartan (zoomnivå 8 eller mer) visas
andras fångster i området som grå nålar. Klick på en nål visar art, bild, datum, vikt, längd, plats och
position – men aldrig vem som fångade den. De egna fångsterna visas som vanligt med färgade nålar.

- `GET /api/andras-fangster?syd=&vast=&nord=&ost=` – andras fångster inom rutan (högst 10° × 20°, högst 200 st)
- `GET /andras-fangster/{id}/bild` – bilden till en fångst på kartan
- Uppladdade bilder rensas från dold information (GPS-position, kamera, namn, kommentarer) innan de sparas,
  se `BildRensare`. Bara rotationen behålls. Bara JPG och PNG tas emot.

Testa: fyll i demokontona i `.env` (se ovan), logga in som demo@fiskeexperten.se med ditt lösenord
och zooma in över Mälaren – där ligger grannens fångster.

## Teknikstack

| Komponent | Teknik |
|-----------|--------|
| Språk | Java 25 (anteman anger 27) |
| Ramverk | Spring Boot 4.2.0 |
| Mallmotor | Thymeleaf + vanlig CSS (`static/css/app.css`, designen från Lovable-prototypen) |
| Säkerhet | Spring Security + OAuth2 Client, Session JDBC |
| Databas | PostgreSQL + PostGIS (via Docker Compose) |
| ORM | Spring Data JPA + Hibernate Spatial |
| AI | Spring AI + Google Gemini |
| Migreringar | Flyway |
| Byggverktyg | Maven |
| Test | Spring Boot Test, Testcontainers |


## Struktur

```
src/main/java/org/example/fiskeexperten/
├── FiskeexpertenApplication.java
├── config/           ← S3-klient och demodata
├── controller/       ← Webbkontroller (/karta, /fangster, /login, …)
├── model/            ← JPA-entiteter (Fangst, Anvandare)
├── repository/       ← Spring Data-repositories
├── service/          ← Affärslogik
└── security/         ← Säkerhetskonfiguration (inloggning, CSRF)

src/main/resources/
├── templates/        ← Thymeleaf-mallar
├── static/css/       ← app.css (all styling, inget byggsteg)
├── static/js/        ← Leaflet-kartan och panel-logik
└── db/migration/     ← Flyway SQL-migreringar
```

## Databas

Tabellerna skapas av **Flyway** vid start (`src/main/resources/db/migration`). PostGIS-tillägget måste finnas
i databasen (postgis-containern skapar det automatiskt).

| Miljövariabel | Standardvärde |
|---------------|---------------|
| `DB_PASSWORD` | `byt_till_ett_starkt_losenord` |

## Bilder i S3 (Garage)

Fångstbilderna sparas i en S3-bucket på Garage-servern (`https://s3.fungover.org`). Bucketen finns
redan där. Fyll i uppgifterna ni fick för Garage i `.env` (se `.env.example`):

| Från Garage | I `.env` |
|-------------|----------|
| `s3.endpoint` | `S3_ENDPOINT` |
| `s3.region` | `S3_REGION` |
| `s3.bucket-name` | `S3_BUCKET` |
| `AWS_ACCESS_KEY_ID` | `S3_ACCESS_KEY` |
| `AWS_SECRET_ACCESS_KEY` | `S3_SECRET_KEY` |

1. **Uppladdning:** formuläret skickar bilden till appen, som sparar den i S3 med en slumpad nyckel
   (`fangster/<uuid>`). Nyckeln sparas på fångsten i databasen.
2. **Visning:** `<img src="/fangster/5/bild">` → appen kollar att fångsten tillhör den inloggade
   användaren, hämtar bilden från S3 och skickar den vidare själv. Garage-servern blockerar bilder
   som bäddas in på andra sidor (`Cross-Origin-Resource-Policy: same-origin`), därför går bilden via
   appen (`S3_DIREKTA_LANKAR=false`, standard).

Inställningarna ligger under `fiskeexperten.s3.*` i `application.properties` och kan sättas med
miljövariabler (`S3_ENDPOINT`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`, `S3_BUCKET`). Byt endpoint och nycklar
för att använda riktig AWS S3 eller en annan S3-tjänst – koden är densamma.

### Köra utan Docker

Sätt `fiskeexperten.bilder.lagring=minne` så sparas bilderna i minnet i stället för i S3 (de försvinner
vid omstart). Appen behöver fortfarande **PostgreSQL med PostGIS** – peka ut den med `POSTGIS_HOST`,
`POSTGIS_PORT`, `POSTGIS_DB`, `POSTGIS_USER` och `POSTGIS_PASSWORD`, och ändra `spring.datasource.url`
i `application.properties` i projektets rot (den har företräde). Docker Compose är redan avstängt
(`spring.docker.compose.enabled=false`).

### Säkerhet

- Bucketen är **privat**. Bilder kan bara läsas via appen, med appens nycklar.
- Egna bilder visas bara för den som äger fångsten.
- Nycklarna är slumpade (UUID), så andras bilder går inte att gissa sig till.
- Bara fotoformat godkänns (jpg, png, webp, gif, heic), max 10 MB. Appen läser filens första byte
  (`BildTyp`) för att se vad den *faktiskt* är – en textfil märkt `image/png` nekas. SVG stoppas
  eftersom det kan innehålla skript.
- Garage-nycklarna ligger bara i `.env`, som finns i `.gitignore`. Lägg aldrig upp dem på GitHub.

## Tester

```sh
./mvnw test                                # Java-tester (startar PostGIS i Docker via Testcontainers, bilder i minnet)
node --test "src/test/js/**/*.test.js"     # tester för karta.js och andras-fangster.js
```
