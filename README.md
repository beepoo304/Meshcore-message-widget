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
