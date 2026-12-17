# LED Powiadomienia

Aplikacja na Androida, która wysyła powiadomienia z telefonu na wyświetlacz LED 32x32 „iPixel Color” (np. LED pixel scherm z Action).
Nazwa aplikacji pojawia się w jej kolorze (WhatsApp na zielono, Messenger na niebiesko…), a treść przewija się na biało. Potem ekran wraca do zegara.

## Zbudowanie APK (GitHub Actions)
1. Utwórz nowe repozytorium na GitHubie (może być prywatne).
2. Wgraj do niego całą zawartość tego folderu (razem z ukrytym folderem `.github`).
3. Wejdź w zakładkę **Actions** → „Build APK”. Po kilku minutach pobierz plik `LED-Powiadomienia-apk` (zip z APK w środku).

## Pierwsze uruchomienie
1. Zainstaluj APK (zezwól na instalację z nieznanych źródeł).
2. **Zamknij aplikację iPixel Color** – ekran przyjmuje tylko jedno połączenie naraz.
3. W aplikacji po kolei: Uprawnienia Bluetooth → Dostęp do powiadomień → Wyszukaj wyświetlacz.
4. Kliknij „Wyślij test”.

Jeśli Android blokuje dostęp do powiadomień („ustawienie ograniczone”): Ustawienia → Aplikacje → LED Powiadomienia → menu ⋮ → „Zezwalaj na ustawienia z ograniczeniami”.

## Tablica
Gdy nie ma powiadomień, ekran sam zmienia się co kilkanaście sekund:
- **zegar**,
- **pogoda** (Open-Meteo, bez klucza): ikonka, max/min dnia, aktualna temperatura, niebieski pasek na dole = szansa opadów,
- **najbliższe wydarzenie** z kalendarza telefonu („Za 25 min: Spotkanie”) – wymaga uprawnienia do kalendarza.

Miasto ustawiasz w aplikacji (domyślnie Częstochowa).

## Gorący Strzał x-kom
W tablicy pojawia się miniaturka produktu i przewijany tekst: nazwa, cena, rabat, ile zostało sztuk i do której trwa promocja.
Strona x-kom.pl jest sprawdzana tylko po 10:00 i 22:00 (ukryta przeglądarka w telefonie). Jeśli odczyt się nie uda, w dzienniku pojawi się fragment tekstu strony – wystarczy go wkleić do Claude'a.

## Muzyka, zdjęcia, filmy
- **Rytm góra/dół + wstawki** (domyślnie) – płynny wbudowany styl 4, a co 20 s na 3 s zegar z temperaturą albo pogoda (do ustawienia).
- **Wizualizer na ramce** – słupki muzyki na krawędziach, w środku godzina, temperatura i data. Rysowany w telefonie, więc wolniejszy (kilka klatek/s – licznik w dzienniku).
- **Wizualizer pełnoekranowy** – 11 słupków w rytm tego, co gra w telefonie (albo z mikrofonu), 5 wbudowanych stylów ekranu.
- **Zdjęcie z galerii** – kadrowane do kwadratu i zmniejszane do 32×32.
- **Fragment filmu** – 2–10 s przerobione na animowany GIF 32×32, który ekran odtwarza w pętli.
- Zdjęcie/animacja zostaje na ekranie (powiadomienia wskakują na chwilę), aż klikniesz „Wróć do tablicy”.

## Ustawienia
- wybór aplikacji (nic nie zaznaczone = wszystkie),
- ukrywanie treści (wtedy widać tylko nadawcę),
- jasność, czas wyświetlania, prędkość przewijania, wielkość tekstu.

Protokół odtworzony na podstawie otwartego projektu pypixelcolor (github.com/lucagoc/pypixelcolor).
