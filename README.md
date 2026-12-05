# Hub Mobile

Неофициальное Android-приложение для управления USB-ЦАП **Moondrop FreeDSP Mini**. Нативный редактор DSP позволяет настраивать эквалайзер без браузера, сравнивать АЧХ наушников с целевыми кривыми и сохранять собственные пресеты.

[![Android](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Releases](https://img.shields.io/badge/GitHub-Releases-181717?logo=github)](https://github.com/Lisenokf/Moondrop-hub-mobile/releases)

**[Скачать APK / Releases](https://github.com/Lisenokf/Moondrop-hub-mobile/releases)** · [Сборки GitHub Actions](https://github.com/Lisenokf/Moondrop-hub-mobile/actions)

## Возможности

| Раздел | Функции |
| --- | --- |
| DSP | 8 полос параметрического EQ, интерактивный график, точное редактирование частоты, Gain и Q, автоматический Preamp, Global Gain, отмена и повтор |
| АЧХ | Original FR, Target FR, нормализация, сравнение исходной и скорректированной кривых, локальный экспериментальный AutoEQ |
| Пресеты | Локальная библиотека с мини-графиками, импорт и экспорт TXT в формате Moondrop Hub |
| Настройки | Material You, светлая, тёмная и AMOLED-темы, плавающая навигация, настройки ползунков и автоприменения |
| Онлайн | Встроенная настольная версия оригинального [Moondrop Hub](https://hub.moondroplab.tech/) с USB/WebHID-мостом |

Нативное управление использует Android USB Host, без root и Shizuku. Поддерживаются чтение параметров, временное применение для прослушивания и отдельное ручное сохранение в память ЦАП. Автоприменение не записывает flash; его настройка сохраняется между перезапусками.

## Измерения и таргеты

Поддерживается импорт TXT, CSV и TSV, а также онлайн-каталоги Squiglink и публичный архив AutoEq: Super* Review, Crinacle, Hawaii Bad Boy, Oratory1990, HypetheSonics, RTINGS и другие. Доступны общие и авторские таргеты. Выбор Original FR и Target FR общий для DSP и АЧХ; загруженные кривые доступны локально.

Доступность отдельных онлайн-источников зависит от структуры сайта и разрешений на скачивание. Архивные измерения могут отличаться от актуальных. При сравнении необходимо учитывать измерительный стенд.

## Совместимость и установка

- Android 9 (API 28) и новее, поддержка USB Host/OTG.
- Устройство: Moondrop FreeDSP Mini, USB VID:PID `35D8:98D4`.
- Для онлайн-режима нужен актуальный Android System WebView. Аппаратное размытие панели доступно на Android 12+.
- Скачайте подписанный APK в [Releases](https://github.com/Lisenokf/Moondrop-hub-mobile/releases) или артефакт успешной сборки в [Actions](https://github.com/Lisenokf/Moondrop-hub-mobile/actions).
- Установите APK, подключите ЦАП и подтвердите USB-разрешение. Сначала считайте его настройки. Перед записью сохраните резервную копию и снизьте громкость.

Сборки с постоянным сертификатом можно устанавливать поверх предыдущих версий с тем же сертификатом. Это экспериментальное приложение; поддержка других ЦАП и всех версий прошивки не гарантируется. Команды обновления прошивки заблокированы. Проверка сохранения во flash требует переподключения устройства.

## Сборка из исходников

Понадобятся JDK 17, Android SDK Platform 35, Build Tools 35.0.0, Gradle 8.9 и Node.js для тестов моста.

```bash
node tests/bridge.test.js
gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. На Windows можно использовать `build-windows.ps1`. Проект также открывается в Android Studio.

GitHub Actions проверяет JS-мост и нативные тесты, собирает APK и сверяет постоянный сертификат. Для подписанной сборки используются репозиторные секреты `HUB_SIGNING_KEYSTORE` и `HUB_SIGNING_PASSWORD`; не публикуйте приватный ключ.

## Технологии и источники

Kotlin, Jetpack Compose, Android USB Host, AndroidX WebKit, Java/JavaScript и Haze.

- [Оригинальный Moondrop Hub](https://hub.moondroplab.tech/)
- [Hub Moon — независимый разбор протокола](https://github.com/MiyukiVigil/Hub_Moon)
- [FreeDSP Studio](https://github.com/EffectiveEquivalent/FreeDSP-Studio)
- [Squiglink Lab](https://github.com/squiglink/lab) и [AutoEq](https://github.com/jaakkopasanen/AutoEq)

## Развитие проекта

История обновлений публикуется в [GitHub Releases](https://github.com/Lisenokf/Moondrop-hub-mobile/releases). Полный архив прежней документации: [история проекта](docs/README-history.md).

Hub Mobile — независимый проект, не аффилированный с Moondrop. Веб-интерфейс и сервисы производителя остаются под его управлением.
