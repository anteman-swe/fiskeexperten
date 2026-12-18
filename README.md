# Fiskeexperten – kombinerat

Fångstdagbok på kartan med AI-analys av fiskebilder. Detta repo kombinerar funktionaliteten från
**min-fangstdagbok** (inloggning, fångstdagbok med karta, CRUD för fångster, PostGIS-positioner)
med techstacken från **anteman-fiskexperten** (Thymeleaf, Spring Security + Session JDBC, Lombok, PostGIS).

*Byggt och testat med Java 25 på eget system.*

## Teknikstack

| Komponent | Teknik |
|-----------|--------|
| Språk | Java 25 |
| Ramverk | Spring Boot 4.2.0 |
| Mallmotor | Thymeleaf + vanlig CSS (`static/css/app.css`) |
| Säkerhet | Spring Security (formulärinloggning, CSRF, BCrypt), Spring Session JDBC |
| Databas | PostgreSQL + PostGIS |
| ORM | Spring Data JPA + Hibernate Spatial |
| AI | Spring AI + Google Gemini (valfritt) |
| Bildlagring | S3 (Garage, Floci eller AWS) |
| Migreringar | Flyway |
| Byggverktyg | Maven |
| Test | Spring Boot Test, Testcontainers, Node.js |

## Projektstruktur

```
src/main/java/org/example/fiskeexperten/
├── FiskeexpertenApplication.java
├── config/           ← S3-klient, demodata
├── controller/       ← Webbkontroller (/karta, /fangster, /login, /api/andras-fangster, /api/artforslag)
├── model/            ← JPA-entiteter (Fangst, Anvandare)
├── repository/       ← Spring Data-repositories
├── service/          ← Affärslogik (FangstService, AnvandarService, BildRensare, ArtforslagService, …)
└── security/         ← Säkerhetskonfiguration (inloggning, CSRF)

src/main/resources/
├── templates/        ← Thymeleaf-mallar
├── static/css/       ← app.css (all styling, inget byggsteg)
├── static/js/        ← Leaflet-kartan och panel-logik
└── db/migration/     ← Flyway SQL-migreringar (V1, V2)
```

## Kör igång lokalt

### Krav

- Java 25
- Maven (eller `./mvnw`)
- PostgreSQL med PostGIS (kan köras via Podman/Docker)
- Node.js (för JavaScript-tester, valfritt)

### 1. Konfigurera miljövariabler

Kopiera `.env.example` till `.env` i projektets rot och fyll i dina värden:

```sh
cp .env.example .env
```

`.env` läses automatiskt av applikationen och finns i `.gitignore` – committar den aldrig.

Minsta konfiguration i `.env`:

```env
# Databas
DB_PASSWORD=postgis

# S3-lagring för bilder (Garage eller AWS S3)
S3_ENDPOINT=https://s3.fungover.org
S3_REGION=us-east-1
S3_ACCESS_KEY=din_access_key
S3_SECRET_KEY=din_hemliga_nyckel
S3_BUCKET=z256f0

# Artförslag med Gemini (valfritt, avstängt som standard)
SPRING_AI_MODEL_CHAT=none
GEMINI_API_KEY=

# Demokonton (valfritt)
FISKEEXPERTEN_DEMO_EMAIL=
FISKEEXPERTEN_DEMO_LOSENORD=
```

### 2. Starta PostgreSQL med PostGIS

Använd Podman eller Docker Compose (PostGIS lyssnar på port 15432 för att inte krocka med en lokal PostgreSQL):

```sh
# Med Podman
podman run --name postgis -e POSTGRES_DB=gis -e POSTGRES_USER=appuser -e POSTGRES_PASSWORD=postgis \
  -p 127.0.0.1:15432:5432 -d postgis/postgis:17-3.5

# Eller med Docker Compose (tjänsten 'postgis' i compose.yaml)
docker compose up -d postgis
```

### 3. Bygg och kör applikationen

```sh
./mvnw spring-boot:run
```

Öppna sedan http://localhost:8080 i webbläsaren.

### 4. Demokonton (valfritt)

Fyll i både `FISKEEXPERTEN_DEMO_EMAIL` och `FISKEEXPERTEN_DEMO_LOSENORD` i `.env` för att skapa
demokonton vid första starten mot en tom databas. Kontona skapas av `DemoData`.

- Adressen som anges i `FISKEEXPERTEN_DEMO_EMAIL` – fyra exempelfångster (Mälaren, Vättern, Hjälmaren, Klarälven). Sätt till `demo@fiskeexperten.se` för att använda den adressen.
- `granne@fiskeexperten.se` – fångster nära Mälaren (visas som andras fångster på kartan). Denna adress är fastställd i koden.

Båda använder samma lösenord som du anger i `FISKEEXPERTEN_DEMO_LOSENORD`.

## Artförslag med Gemini

Applikationen kan använda Spring AI och Google Gemini för att föreslå fiskart utifrån en uppladdad bild.
AI-funktionen är **valfri** och avstängd som standard (`SPRING_AI_MODEL_CHAT=none`).

### Aktivera Gemini

1. Skaffa en API-nyckel från [Google AI Studio](https://aistudio.google.com/apikey).
2. Lägg till i `.env`:

```env
SPRING_AI_MODEL_CHAT=google-genai
GEMINI_API_KEY=din_api_nyckel
```

3. Starta om applikationen.

4. Logga in, klicka på **Ny fångst**, ladda upp en bild och klicka på **Föreslå art**.

API-nyckeln är personlig och ska aldrig delas eller committas.

## Bilder i S3

Fångstbilder sparas i en S3-kompatibel bucket (t.ex. Garage eller AWS S3).

### Konfiguration

Ange följande i `.env`:

| Variabel | Beskrivning | Exempel |
|----------|-------------|---------|
| `S3_ENDPOINT` | Adress till S3-tjänsten | `https://s3.fungover.org` |
| `S3_REGION` | AWS-region | `us-east-1` |
| `S3_ACCESS_KEY` | Åtkomstnyckel | från Garage/AWS |
| `S3_SECRET_KEY` | Hemlig nyckel | från Garage/AWS |
| `S3_BUCKET` | Bucketnamn | `z256f0` |

### Säkerhet

- Bucketen måste konfigureras som **privat** i S3-tjänsten (Garage/AWS) – verifiera att ingen kan lista eller läsa bilder utan appens nycklar. Applikationen tvingar inte bucketens åtkomstpolicy.
- Bilder nås bara via appen. Egna fångstbilder kräver att du äger fångsten (`/fangster/{id}/bild` i `KartaController`); andras fångstbilder kan ses av alla inloggade användare (`/andras-fangster/{id}/bild` i `AndrasFangsterController`), men ägaren visas aldrig.
- Bildnyckeln är ett slumpat UUID, så det går inte att gissa sig till andras bilder.
- Uppladdade bilder rensas från dold metadata (GPS-position, kamera, namn, kommentarer) innan de sparas.
  Bara rotationen behålls (för att mobilbilder ska visas rätt).
- Bara JPEG och PNG accepteras. Andra format (inkl. SVG) nekas eftersom de kan innehålla skript.
- Max filstorlek: 10 MB.

### Köra utan S3 (minneslagring)

För tester utan S3, sätt i `.env`:

```env
fiskeexperten.bilder.lagring=minne
```

Bilder sparas då i minnet och försvinner vid omstart.

## Andras fångster på kartan

Alla fångster syns för andra, alltid anonymt. När du zoomar in på kartan (zoomnivå 8 eller mer) visas
andras fångster i området som grå nålar. Klick på en nål visar art, bild, datum, vikt, längd, plats och
position – men aldrig vem som fångade den. Dina egna fångster visas som vanligt med färgade nålar.

- `GET /api/andras-fangster?syd=&vast=&nord=&ost=` – andras fångster inom rutan (högst 10° × 20°, högst 200 st)
- `GET /andras-fangster/{id}/bild` – bilden till en annans fångst (rensad från metadata)

## Databas

Tabellerna skapas av **Flyway** vid start (`src/main/resources/db/migration`). PostGIS-tillägget måste finnas
i databasen.

### Databasanslutning

Det finns två `application.properties`-filer:

1. `application.properties` i projektets rot (läses när appen körs därifrån) — har företräde och
   hardkodar `spring.datasource.url` och `spring.datasource.username`. POSTGIS_*-variablerna nedan
   påverkar **inte** anslutningen om den här filen används.
2. `src/main/resources/application.properties` — använder `${POSTGIS_*}` med standardvärden, men
   överskrivs av rot-filen om båda finns.

Om du vill styra anslutningen med miljövariablerna nedan, ta bort eller kommentera ut raderna för
`spring.datasource.url` och `spring.datasource.username` i projektets rot-`application.properties`.

| Miljövariabel | Standardvärde | Beskrivning |
|---------------|---------------|-------------|
| `DB_PASSWORD` | `postgis` | Lösenord för databasanvändaren `appuser` (används i rot-`application.properties`) |
| `POSTGIS_HOST` | `localhost` | Databashost (endast i `src/main/resources/application.properties`) |
| `POSTGIS_PORT` | `15432` | Databasport (endast i `src/main/resources/application.properties`) |
| `POSTGIS_DB` | `gis` | Databasnamn (endast i `src/main/resources/application.properties`) |
| `POSTGIS_USER` | `appuser` | Databasanvändare (endast i `src/main/resources/application.properties`) |

`spring.jpa.hibernate.ddl-auto` är satt till `validate`, så Hibernate ändrar inte schemat – det ägs av Flyway.

## Säkerhet

- Inloggning sköts av Spring Security med formulärinloggning.
- Lösenord lagras haschade med BCrypt (`DelegatingPasswordEncoder`).
- CSRF-skydd är aktiverat på alla POST-förfrågningar.
- Sessioner sparas i databasen med Spring Session JDBC (överlever omstart).
- CSRF-token skickas som dolt fält i alla formulär.

## Deployment på egen server (Podman)

Den här applikationen är konfigurerad för att köras med **rootless Podman** på en egen server, med
**Traefik** som reverse proxy och **zrok** för publika HTTPS-tunnlar (ingen egen domän behövs).

### Filer

| Fil | Beskrivning |
|-----|-------------|
| `compose.prod.yaml` | Bygger och kör alla tjänster lokalt (inkl. app-byggnation) |
| `compose.prod.server.yaml` | Använder färdiga images, avsedd för servern |
| `.env.prod.example` | Mall för miljövariabler på servern |
| `.env.example` | Mall för miljövariabler vid lokal utveckling |

### Steg 1: Förbered servern

Se till att du har:

- Podman installerat
- `podman.socket` igång: `systemctl --user enable --now podman.socket`
- `podman-compose` installerat (t.ex. via `pipx install podman-compose`)

Kontrollera socket-sökvägen:

```sh
podman info --format '{{.Host.RemoteSocket.Path}}'
```

Den är vanligtvis `/run/user/1000/podman/podman.sock` för rootless Podman.

### Steg 2: Konfigurera .env på servern

```sh
cp -n .env.prod.example .env
nano .env
```

Fyll i minst:

```env
S3_ACCESS_KEY=din_access_key
S3_SECRET_KEY=din_hemliga_nyckel
ZROK_TOKEN=din_zrok_token
```

### Steg 3: Bygg och spara app-image (på din dator)

```sh
./mvnw package -DskipTests
podman build -t localhost/fiskeexperten-app:0.0.1-SNAPSHOT -f Containerfile .
podman save -o fiskeexperten-app.tar localhost/fiskeexperten-app:0.0.1-SNAPSHOT
```

Kopiera sedan `fiskeexperten-app.tar`, `compose.prod.server.yaml` och `.env.prod.example` till servern.

### Steg 4: Starta på servern

```sh
# Ladda in image
podman load -i fiskeexperten-app.tar

# Skapa .env om du inte redan gjort det
cp .env.prod.example .env
nano .env

# Starta alla tjänster
podman-compose -f compose.prod.server.yaml up -d
```

### Steg 5: Hämta den publika zrok-URL:en

```sh
podman logs fiskeexperten-zrok
```

Du får en URL som `https://XXXX.share.zrok.io`. Där når du applikationen publikt via HTTPS (zrok sköter TLS).

Tjänsterna i `compose.prod.server.yaml`:

- `postgis` – PostgreSQL med PostGIS (port 15432 internt)
- `app` – Spring Boot-applikationen (port 8080 internt, nås via Traefik)
- `traefik` – Reverse proxy (port 80 internt, routar till appen)
- `zrok` – Publika HTTPS-tunnel (dela `traefik:80`)

### Uppdatera appen på servern

```sh
# På din dator
./mvnw package -DskipTests
podman build -t localhost/fiskeexperten-app:0.0.1-SNAPSHOT -f Containerfile .
podman save -o fiskeexperten-app.tar localhost/fiskeexperten-app:0.0.1-SNAPSHOT
scp fiskeexperten-app.tar compose.prod.server.yaml användare@server:/sökväg/

# På servern
podman-compose -f compose.prod.server.yaml down
podman load -i fiskeexperten-app.tar
podman-compose -f compose.prod.server.yaml up -d
```

## Tester

```sh
# Java-tester (kräver PostGIS via Testcontainers)
./mvnw test

# JavaScript-tester (karta, andras-fangster, artforslag)
node --test "src/test/js/**/*.test.js"
```

Java-testerna startar en tillfällig PostGIS-databas via Testcontainers (kräver Docker/Podman).
JS-testerna körs med Node.js inbyggda testverktyg.

## Säkerhet och miljövariabler

- `.env` och `.env.prod.example` finns i `.gitignore` – committar aldrig dessa.
- Reella S3-nycklar och zrok-tokens sätts bara via `.env` eller miljövariabler på servern.
- API-nyckeln för Gemini sätts i `GEMINI_API_KEY` i `.env`.
- Miljövariabler i terminalen har företräde framför värden i `.env`.

## Licens

Ingen licens angiven.