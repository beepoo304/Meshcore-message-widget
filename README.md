# Meshcore message widget

Widget na ekran główny Androida w stylu WhatsAppa, który pokazuje wiadomości z sieci **MeshCore**
pobierane z API CoreScope.

## Co pokazuje widget

Każda wiadomość ma awatar z inicjałem nadawcy, nazwę nadawcy, godzinę, treść oraz kolorową etykietę źródła:

| Etykieta | Kolor | Źródło |
|---|---|---|
| `DIRECT` | zielony | wiadomość prywatna do Ciebie, odszyfrowana Twoim kluczem prywatnym |
| `#bot`, `#katowice`, … | niebieski | kanał hashtag z Twojej listy; nazwa kanału pochodzi z API |
| `PRV Nazwa` | fioletowy | kanał prywatny dodany po kluczu albo z kodu QR |
| `@Pawel · #kanał` | pomarańczowy | wzmianka o Tobie w jednym z kanałów z Twojej listy |

W nagłówku widgetu jest licznik do następnego odświeżenia (np. `07s`) i ikona ⟳.
Jedno dotknięcie widgetu odświeża od razu, a w trakcie pobierania ikona się kręci.
Dwa szybkie dotknięcia otwierają ustawienia.

Stopka pokazuje, z którego API pochodzą dane. Gdy serwer nie odpowiada, pojawia się czerwony komunikat,
np. `✕ API1 padło → zmieniono na API2`, albo `✕ Wszystkie API padły`.

## Ustawienia (ikona aplikacji)

- **Ja** – nazwa do wzmianek (bez `@`) i Twój klucz prywatny MeshCore (128 znaków hex, eksport z aplikacji companion), potrzebny do DIRECT.
- **Kanały #** – lista; „+ Dodaj kanał #” po nazwie (np. `#katowice`), po kluczu albo z kodu QR.
- **Kanały PRV** – linia `nazwa|klucz` albo sam klucz (32 lub 64 znaki hex). Przyciski: **QR ze zdjęcia** (zrzut ekranu lub zdjęcie kodu) i **Wklej link `meshcore://`**.
- **Kontakty DIRECT** – linia `nazwa|klucz publiczny` (64 znaki hex), też z QR albo linku.
- **Powiadomienia PUSH** – osobny przełącznik dla DIRECT, kanałów PRV, kanałów # i wzmianek @. Każda grupa ma też osobny kanał powiadomień w ustawieniach systemu Android. Na pasku statusu widać kopertę.
- **Odświeżanie** – jeden globalny interwał 2–60 s.
- **Serwery API** – trzy adresy, przełączane po kolei przy awarii. Domyślnie:
  1. `meshcorekk.xyz`
  2. `mc.inside.net.pl`
  3. `analyzer.marwoj.net`

Wzmianki są wyszukiwane tylko w kanałach dodanych do listy (hashtag albo PRV).

## Jak to działa

- Kanały hashtag znane serwerowi: `GET /api/channels/{#nazwa}/messages`.
- Kanały PRV i hashtagi nieznane serwerowi: `GET /api/packets?type=5` i lokalne odszyfrowanie `GRP_TXT` (HMAC-SHA256 + AES-128-ECB).
- DIRECT: `GET /api/packets?type=2` i lokalne odszyfrowanie `TXT_MSG` wspólnym sekretem X25519 (klucz prywatny + klucz publiczny kontaktu).
- Pakiety jak w MESHCORE-WIDGET-OBSERVER-x2: pierwsze pobranie 500 DIRECT + 500 kanałowych, potem po 20 najnowszych (przy luce znowu 500). Zapamiętywane są tylko hashe, surowe pakiety nie są zapisywane.
- Usługa pierwszoplanowa tyka co sekundę (licznik na widgecie) i pobiera dane co ustawiony interwał, także przy wyłączonym ekranie. Uruchamia się po restarcie telefonu.

Klucze zostają w telefonie. Do serwera wysyłane są tylko zapytania o pakiety.

## Budowanie

```
gradle assembleDebug
```

GitHub Actions buduje APK przy każdym pushu. APK jest podpisane stałym kluczem z repo (`app/msgwidget-ci.p12`), więc każda nowa wersja instaluje się jako aktualizacja. Wersja to `0.3.<numer buildu>` i jest widoczna w aplikacji (⚙ → O aplikacji). Buildy z `main` trafiają też do Releases.

Rozwiązania wzorowane na [MESHCORE-WIDGET-OBSERVER-x2](https://github.com/beepoo304/MESHCORE-WIDGET-OBSERVER-x2) i [M2](https://github.com/beepoo304/M2).


## Instalacja i aktualizacje

Wydania APK są podpisywane tym samym stałym kluczem CI zapisanym w prywatnym repozytorium (`app/msgwidget-ci.p12`). Nie zmieniaj tego pliku ani danych `signingConfigs.ci`, ponieważ kolejne APK muszą zachować ten sam podpis. Pierwsza instalacja wydania podpisanego tym kluczem wymaga usunięcia wcześniejszej instalacji podpisanej innym kluczem; kolejne wydania będą już instalowane jako aktualizacje.
