# Meshcore message widget

Widget Androida pokazujący historię wiadomości MeshCore z API CoreScope.

## Wiadomości

- **DIRECT** – wiadomości prywatne odszyfrowane kluczem prywatnym użytkownika i kluczami kontaktów.
- **Kanały hashtag** – wszystkie wiadomości z kanałów na liście; wzmianki `@Pawel` są oznaczane osobną etykietą, ale pozostałe wiadomości nie są ukrywane.
- **Kanały PRV** – wiadomości odszyfrowane lokalnie kluczem kanału.
- Historia jest sortowana od najnowszych i przechowywana w SQLite bez limitu 100 rekordów.
- Historia PRV jest przy każdym odświeżeniu skanowana stronami bez globalnego znacznika „już pobrano”. Dzięki temu dodanie kolejnego kanału PRV pozwala odszyfrować także starsze pakiety, które wcześniej pobrano dla innego kanału. Skanowanie obejmuje do 20 stron po 500 pakietów udostępnianych przez API.
- Przy kolejnych odświeżeniach synchronizacja zaczyna od najnowszej strony i kończy po dojściu do pierwszego znanego rekordu. Po dłuższej przerwie pobiera kolejne strony aż do znalezienia punktu synchronizacji. Utrwalone hashe pakietów oraz klucze wiadomości zapobiegają duplikatom.
- Historia jest dostępna offline i przetrwa zamknięcie aplikacji oraz restart telefonu.
- Przy aktualizacji istniejąca historia z SharedPreferences `messages_v3` jest automatycznie migrowana do SQLite.

## Ustawienia

- **Ja** – nazwa do wzmianek (bez `@`) i prywatny klucz MeshCore (128 znaków hex), wymagany do DIRECT.
- **Kanały #** – lista kanałów po nazwie, kluczu albo QR.
- **Kanały PRV** – wpis `nazwa|klucz` albo sam klucz; możliwy import QR.
- **Kontakty DIRECT** – wpis `nazwa|klucz publiczny` (64 znaki hex).
- Osobne przełączniki powiadomień DIRECT, PRV, hashtag i wzmianek.
- Interwał odświeżania 2–60 s.
- Trzy serwery API z automatycznym przełączaniem po awarii.

## Ograniczenia źródła

API CoreScope udostępnia historię stronicowaną. Import jednorazowy i uzupełnianie po przerwie są ograniczone do 20 stron po 500 rekordów. Aplikacja zachowuje lokalnie całą historię pobraną i odszyfrowaną; nie odzyska pakietów, których serwer już nie udostępnia. Jeśli endpoint ignoruje parametr offset, aplikacja wykrywa powtarzającą się stronę i bezpiecznie kończy pobieranie.

## Budowanie

```
gradle assembleDebug
```

GitHub Actions buduje APK przy każdym pushu do `main`, publikuje artefakt i release. Wersja APK ma postać `0.3.<numer buildu>`.

## Znane problemy (diagnoza 6.12.2026, do naprawy)

Zdiagnozowane, jeszcze niepoprawione.

### 1. Widget się wiesza / „tab" się zamyka / licznik stoi na 00 s

`MessagePollingService` to usługa pierwszoplanowa typu `dataSync`. Jest startowana z `BootReceiver` (BOOT_COMPLETED) oraz z `MessageWidgetProvider.onUpdate` (z tła). Android 14+ **zabrania** startu FGS `dataSync` z boota i z tła, więc `startForeground` w `onCreate` (`MessagePollingService.kt:34`) rzuca `ForegroundServiceStartNotAllowedException`. Wyjątek nie jest łapany → ubija cały proces → otwarta aktywność się zamyka, a usługa tykająca co 1 s nie wstaje, przez co nagłówek i licznik odświeżania zostają zamrożone.

Log:
```
ForegroundServiceStartNotAllowedException: FGS type dataSync not allowed to start from BOOT_COMPLETED!
  at pl.beepoo.messagewidget.MessagePollingService.onCreate(MessagePollingService.kt:34)
```

Kierunek naprawy:
- `onCreate`: owinąć `startForeground` w try/catch → `stopSelf()` zamiast crasha (`running = false`).
- `BootReceiver`: na SDK ≥ 34 nie startować FGS, tylko `Refresher.refreshNow(context, goAsync())` (jednorazowe odświeżenie bez usługi) + odświeżenie widgetu.
- Usługa tykająca i tak rusza z aktywności oraz z dotknięcia widgetu (kontekst foreground — dozwolone).

### 2. Ten sam pakiet duplikuje się na liście

Deduplikacja opiera się na `id` (`kind|channel|id`). Gdy pakiet nie ma `hash`/`id`, `MessageRepository.packetIdentity` używa `stableId(packet.toString())` — a `toString()` całego JSON-a pakietu może zawierać zmienne pola (np. snr/rssi/age), więc **ten sam komunikat dostaje nowe `id` przy każdym odświeżeniu** i jest zapisywany ponownie.

Kierunek naprawy:
- `MessageStore.identity` oprzeć na treści (`kind|channel|sender|timestamp|text`) zamiast na `id`.
- Dedup także przy odczycie (`read`), żeby już istniejące duplikaty zniknęły bez czyszczenia bazy (historia zostaje).
