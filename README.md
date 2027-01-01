# Vider TV (nieoficjalny)

Nieoficjalny odtwarzacz serwisu vider.info na Android TV, przystawki i projektory z Androidem.
Aplikacja nie jest powiązana z serwisem; za treści odpowiadają jego użytkownicy.

## Funkcje

- ekran główny z sekcjami strony głównej serwisu i wierszem „Ostatnio oglądane”,
- wyszukiwarka z doczytywaniem kolejnych stron,
- odtwarzacz sterowany pilotem: OK — pauza, lewo/prawo — przewijanie, Wstecz — wyjście z zapamiętaniem pozycji,
- aktualizacje z wydań (Releases) tego repozytorium: automatyczne sprawdzanie przy starcie (można wyłączyć) albo ręcznie przyciskiem „Aktualizacje” na dole ekranu głównego.

Wymagany Android 7.1.1 lub nowszy (starsze systemy nie ufają certyfikatom serwisu).

## Instalacja

Pobierz `vider-tv.apk` z najnowszego wydania i otwórz go na urządzeniu (trzeba zezwolić na instalację z nieznanych źródeł).

## Budowanie

Bez Gradle, samymi narzędziami Android SDK. Potrzebne: JDK 17, `build-tools` 34 i platforma `android-34`.

```bash
export JAVA_HOME=/sciezka/do/jdk-17
export BUILD_TOOLS=/sciezka/do/sdk/build-tools/34.0.0
export ANDROID_JAR=/sciezka/do/sdk/platforms/android-34/android.jar
bash build.sh
```

Skrypt przy pierwszym uruchomieniu tworzy klucz `signing.keystore`. Nie trafia on do repozytorium —
trzeba go zachować, bo każda aktualizacja musi być podpisana tym samym kluczem.

## Wydawanie nowej wersji

1. Podnieś `VERSION_CODE` i `VERSION_NAME` w `build.sh`, zbuduj APK.
2. Utwórz na GitHubie wydanie z tagiem `v<VERSION_NAME>` (np. `v1.3`) i dołącz do niego `vider-tv.apk`.

Aplikacja porównuje tag najnowszego wydania ze swoją wersją i proponuje aktualizację.
Adres repozytorium jest w `Updater.java` (stała `REPO`).
