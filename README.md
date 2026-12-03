# Meshcore message widget

Widget Androida pokazujący historię wiadomości MeshCore z API CoreScope.

## Wiadomości

- **DIRECT** – wiadomości prywatne odszyfrowane kluczem prywatnym użytkownika i kluczami kontaktów.
- **Kanały hashtag** – wszystkie wiadomości z kanałów na liście; wzmianki `@Pawel` są oznaczane osobną etykietą, ale pozostałe wiadomości nie są ukrywane.
- **Kanały PRV** – wiadomości odszyfrowane lokalnie kluczem kanału.
- Historia jest sortowana od najnowszych i przechowywana w SQLite bez limitu 100 rekordów.
- Przy pierwszym uruchomieniu aplikacja pobiera dostępne okno historii z API (do 500 pakietów danego typu / 500 wiadomości kanału).
- Przy kolejnych odświeżeniach pobierane jest pełne bieżące okno API. Utrwalone hashe pakietów oraz klucz wiadomości zapobiegają ponownemu dodawaniu tych samych rekordów.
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

API CoreScope zwraca ograniczone, bieżące okno pakietów. Aplikacja zachowuje lokalnie całą historię, którą udało się pobrać i odszyfrować, ale nie może odzyskać pakietów, których serwer już nie udostępnia w tym oknie. Zakres pierwszego importu wynosi obecnie maksymalnie 500 pakietów na typ i 500 wiadomości na kanał.

## Budowanie

```
gradle assembleDebug
```

GitHub Actions buduje APK przy każdym pushu do `main`, publikuje artefakt i release. Wersja APK ma postać `0.3.<numer buildu>`.
