# Build 19: Hangout 711 access

Use the user-confirmed current Crinacle 711 page. Remove unconditional live target exclusion; public declarative config discovery may run, while explicit target restrictions and HTTP access denials still stop retrieval. Known graph target labels are candidates, not verified direct file URLs. Add an external browser link and clarify page versus file access. No cookie forwarding, authentication bypass or USB access for Hangout. Direct downloads still require runtime verification.

# Build 19: source-specific targets

Target picker shares the Original FR provider list plus common targets. Live public Squiglink target names are extracted from declarative config arrays without executing JS; HBB has a labeled list fallback based on its public page. No restricted Crinacle live target retrieval. Generic generated AutoEQ/Equalized placeholders excluded; real AutoEq in-ear remains a separate fixed target. Archived AutoEq reference columns are offered per model and explicitly labeled, not attributed as the reviewer's personal target. Direct file availability and config variants remain runtime-dependent.

# Build 19 follow-up

Additional public AutoEq catalogs: Crinacle (archived, not live), RTINGS and other authors; files are pinned to an upstream revision. HBB live target tries documented legacy locations, and a separately labeled public Squiglink lab snapshot is available. Additional verified AutoEq target filenames include Oratory1990, Harman IE 2016/2017, diffuse field, JM-1 and LMG. Target candidates are tried sequentially, not averaged. HTTP 403 is not bypassed. All live network paths still need device verification. Preset library validates rounded TXT before committing; undo grouping includes calculated preamp changes.

# v0.15 Native — Build 19: preset curves, calculated preamp, source reliability

Presets now use the Hub eight-line TXT payload internally and externally. Legacy JSON library is read without altering its old storage; next library write migrates to v2 TXT. Global remains current on load, preamp is calculated from combined digital EQ (whole-dB conservative attenuation, independent of global); raw hardware preamp remains in readback and internal recovery snapshots. No automatic hardware write on startup/import. Mini plots show relative PEQ only. FR parser tolerates bounded trailing text, rejects text inside numerical table. Public AutoEq raw-column CSV sources added, kept by author/rig; access-denied Crinacle not bypassed. Runtime validation still needed.

# v0.15 Native — Build 18: multiple FR providers and Hub TXT

Provider selector: Super Review, Crinacle 711, HBB, Precogvision, RikudouGoku, Timmy, Avishai. Public graph sites verified; direct directory URLs are legacy-layout candidates and require runtime verification. No bypass of access restrictions. Catalogs remain separated and download on demand; missing catalogs show errors. Hub TXT import/export uses numbered filters, one gain decimal and three Q decimals, no preamp/global header; exact active LSQ/PK fixture tested; disabled/pass conventions not yet verified against website. JSON remains full backup. Desktop WebView always uses desktop UA, removes PC toggle; explicit USB connect authorizes known DSP commands, with manual revocation switch, page/detach revocation and Mini range checks. Firmware commands remain blocked. Physical write and online catalog testing required.

# v0.15 Native — Build 17: shared FR and online catalog

Shared selected Original/Target curves in DSP and FR; DSP includes Global and optional Preamp, FR shape comparison excludes both and aligns corrected response at reference when normalized. Runtime online downloads with provider labels and local curve library. Squiglink public phone_book directory is best-effort, with verified CHU II seed and no claim of complete cross-provider index. AutoEq targets are separately sourced; match measurement rig before fitting. No bulk dataset redistribution. Existing imported files stay intact. Permanent signing unchanged.

# Hub Mobile — 0.15.0-alpha Native

Persist auto-preview preference separately from USB session authorization. No automatic writes on startup, resume, import or successful device read; the next deliberate editor change may trigger volatile preview. On errors suspend until reread or explicit re-enable. Local FR measurement/target import, logarithmic interpolation and comparison with current EQ, experimental eight-band greedy AutoEQ, named preset library with JSON and PK-only AutoEQ text import/export, legacy draft recovery. Imported/calculated settings load into local editor only; use manual Apply to audition. No online FR catalog, official proprietary Hub config schema or cloud synchronization yet. Permanent signing retained.

# v0.14 Native — dock polish (build 15)

Removed tab press ripple only within the floating dock to avoid a second competing pill. Icon/label color follows the moving indicator instead of an independent animation. Compact label line height and small optical icon offset center the icon/label group. Version name stays 0.14.0-alpha; Android versionCode increments to 15. Haze backdrop, DSP/USB and permanent signing unchanged. Visual verification on device still required.

# Hub Mobile — 0.14.0-alpha Native

The selected floating navigation pill is now one moving foreground indicator with a damped spring, subtle elastic stretch, animated icon colors and bounds-aware RTL geometry. Backdrop Haze blur and auto-apply behavior are unchanged. Standard Compose animation duration scaling is respected. Device visual testing remains necessary. Permanent signing retained.

# Hub Mobile — 0.13.0-alpha Native

Floating rounded dock with actual Haze 1.1.1 content-backed blur (Android 12+), neutral theme-based contrast tint and sharp tab icons; older Android uses a translucent themed surface. No fixed blue/purple backdrop. Scrollable tabs extend underneath the dock and reserve end padding; fixed DSP controls reserve clearance. Auto-apply can be switched off even during a USB operation, also from the DSP header. Generation tokens invalidate queued or preflight previews before writes start. Already-started transactions finish and verify; no additional automatic writes or flash. Explicit manual preview remains available when auto is off. Permanent signing and USB flash restrictions retained. Visual behavior and hardware still need physical testing.

# Hub Mobile — 0.12.0-alpha Native

Volatile auto apply cannot issue flash commands at transport level. Changed-field preflight and verification for preview; full snapshot for explicit save. Match band index on reads, up to three read attempts, paced HID exchanges, separate read-only session after manual flash; never replay write or flash. If a completed volatile write loses readback, reopen read-only HID for targeted verification; a manual save is deferred to another explicit tap in that case. Save only changed flash sections (PEQ bands vs gain/preamp offset, per reverse engineered protocol). Global gain integer −18…0 dB and editor/write Q 0.1…10, per user hardware feedback. Broad decoder retained for legacy values. Shelf/Q2.30 checks still apply. Physical timing and persistent behavior require device testing. Signed builds retain v0.9 certificate.

# Hub Mobile — 0.11.0-alpha Native

Flat baseline and corrected curve include global gain (optional dashed preamp curve); reference normalization anchors the original flat line, not the corrected curve. With flat source reference frequency has no effect; real FR import remains unimplemented. Integer global gain enforced in editor and write packet. Session-only opt-in auto apply after 650ms quiet period, no auto flash; bounded coalescing undo/redo. Explicit Save applies remaining changes, verifies, saves and reads back automatically. Readback verifies active state, not independent flash contents; power-cycle verification still required. Editing pauses while USB transaction runs. Prior original backup preserved across successive verified applies. Permanent signing unchanged. Hardware testing required.

# Hub Mobile — 0.10.0-alpha Native

Default EQ-only reference normalization 60 dB at 500 Hz, configurable or switchable to gain view. Not calibrated SPL or measured headphone FR. Exact official graph visual parity not verified. Experimental explicit Mini writes: fresh read, require active custom slot 7 and matching HID descriptor, backup decoded parameters and raw bands before change, write only changed bands and gains, check Q2.30 range and quantized stability, read back and verify parameters and changed coefficient bytes, separate flash confirmation. No firmware or automatic slider writes. On any failure stop, reread and use backup; partial volatile changes possible. Verify persistence by physical reconnect. Source: Hub Moon reverse engineering (MIT), independently described 0x4B commands. Native writes not yet physically validated on Mini. Permanent signing unchanged.

# Hub Mobile — 0.9.0-alpha Native

Enumerates supported USB devices without permission; manual selection grants access and reads PEQ. One fresh HID session retry on firmware-response timeout. Relative fader movement by default, optional absolute mode in settings. LP/HP exposed for local editing, gain disabled for pass filters. Slot and DSP calculation rate moved to settings. Native device writes remain disabled. Persistent signing requires repository secrets (SIGNING.md). Lower gain bound remains provisional. Physical-device retry and UI behavior require testing.

# Hub Mobile — 0.8.0-alpha Native

Refined native UI: summed-response markers without numbering, consistent drag mapping including shelf half-gain, shared provisional Hub gain range -18 to +12 dB (Mini independent registry reports ±12; lower bound not hardware verified), vector icons, small editable preamp in graph header, full-screen USB search, automatic reread on return from Online, reset confirmation and theme-matched system bars. Mini menu offers OFF/LSQ/PK/HSQ, preserves decoded LP/HP if present. Read-only native transport unchanged; FR/AutoEQ not implemented. Existing decoded values are not clipped until editing. Sources: https://github.com/MiyukiVigil/Hub_Moon and https://github.com/EffectiveEquivalent/FreeDSP-Studio.

# Hub Mobile — 0.7.0-alpha Native

Native Kotlin/Jetpack Compose offline editor. Eight mixer faders, log-frequency response, precise edit dialogs, automatic USB scan/read, one Android permission request, theme/system dynamic colors/custom accent. Offline reads only; no hardware write or firmware commands. Legacy online Activity retains v0.6 USB/WebHID and writes; it is opened from Settings, not used for the native editor. Native reads use a short-lived exclusive HID session; no audio interface is claimed. Preset/FR/AutoEQ feature parity is not complete. Native hardware compatibility and compact layout require device testing.

# Hub Mobile — 0.6.0-alpha

## Offline editor 0.6

Automatically reads all eight bands after USB connection; explicit reread remains. Unsaved editor state is stored in a separate recovery draft before reading. Selected-band mobile editor, precise typed fields, step buttons and logarithmic frequency/Q sliders. Interactive chart with filter markers, exact probe, fixed/auto scale, individual filter and pregain traces. Shelf slope calculation follows Hub Moon's reverse engineering of Moondrop Hub (not ordinary peaking Q), 96 kHz RBJ; 2049+ samples including band centers, warnings for Q2.30 overflow. No measured headphone FR or device measurement is implied. Hardware writes remain disabled offline. Online mode and Java/USB bridge unchanged.


## Offline alpha 0.5

Local responsive UI, no network requests in offline mode. USB reads only (firmware, active slot, pregain, DAC offset, eight PEQ bands), local draft editor and graph. Use Online to return to the existing v0.4 site. No hardware writes from offline mode. Protocol references: Hub Moon public reverse engineering and read_peq_index; Mini response parsing requires physical verification. The graph estimates EQ at 96 kHz and excludes DAC offset. Offline mode does not imply the old online site is offline.


Неофициальный экспериментальный WebHID-мост для Moondrop FreeDSP Mini (35D8:98D4). Это исходный проект Android Studio, не готовый APK. Приложение загружает оригинальный сайт https://hub.moondroplab.tech/; веб-интерфейс и серверы остаются под управлением Moondrop. Исходники Trivium не копировались. Реализация написана на Java и JavaScript, с AndroidX WebKit. Прошивку телефона/ЦАП не меняет. Root, Shizuku, Android API 37.1 не нужны.

## Изменения в 0.3.0-alpha

- Разрешена запись команд подтверждённого протокола `1/1` (сохранить PEQ в flash) и `1/4` (сохранить gain/offset в flash) только после ручного включения «Запись»; разрешены исключительно пакеты с нулевым телом, не чаще раза в 2 секунды для каждой команды. Никакие команды прошивки не разблокированы.
- В логе отображается блокируемый пакет и состояние разрешения записи; сообщение «Flash save command submitted» подтверждает только передачу USB-пакета, а не сохранение в устройстве. После теста нужно заново подключить кабель и считать PEQ.
- Переработаны виртуальные размеры страницы: WebView больше не масштабируется физическим преобразованием View, вместо этого устанавливается виртуальная ширина через meta viewport. Должно уменьшить мерцание/исчезновение отрисовки, но требует аппаратной проверки и не исправляет недостатки CSS самого сайта.
- Режим «Экран» перезагружает сайт и сбрасывает временное разрешение записи. Выбирай режим перед подключением FreeDSP Mini.

## Сборка на Windows

1. Установить Android Studio (https://developer.android.com/studio). В SDK Manager установить Android SDK Platform 35 и Android SDK Build-Tools 35.0.0; принять лицензии. Нужен JDK 17 (встроенный JBR Android Studio 17/21 также подходит для Gradle 8.9). Нужен доступ к Google Maven, Maven Central и services.gradle.org.
2. Распаковать архив. Открыть PowerShell в папке проекта, где находятся settings.gradle и build-windows.ps1.
3. Выполнить `powershell -NoProfile -ExecutionPolicy Bypass -File .\build-windows.ps1` (только для этого процесса PowerShell). Скрипт найдёт стандартный SDK/JBR, скачает Gradle 8.9 с проверкой SHA-256 и запустит сборку. При нестандартных путях предварительно задать JAVA_HOME / ANDROID_HOME.
4. APK: `app/build/outputs/apk/debug/app-debug.apk`. Установить на телефон; Android может запросить разрешение на установку из этого источника. Либо `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

Можно также открыть проект в Android Studio и использовать Gradle 8.9 (в проекте нет wrapper JAR) либо системный `gradle :app:assembleDebug`.

## Сборка без Android Studio — GitHub Actions

Создать пустой приватный репозиторий GitHub. Загрузить в корень ВСЕ файлы проекта, включая `.github/workflows/build.yml` (не сам ZIP). Через Git:

```sh
git init
git add .
git commit -m "Hub Mobile alpha"
git branch -M main
git remote add origin https://github.com/YOUR_NAME/YOUR_REPO.git
git push -u origin main
```

Вкладка Actions → Build test APK → успешный запуск → Artifacts → Hub-Mobile-alpha-debug. Распаковать полученный архив и установить app-debug.apk. Workflow запускает JS-тест и сборку; первый запуск не проверен в исходной среде. Не публикуйте личные данные или токены в репозитории. Debug-подпись GitHub может отличаться между сборками; если Android не разрешит обновление, удалить старую тестовую версию приложения (это не удаляет аппаратный PEQ ЦАП).

## Первая проверка (без записи)

1. Сохранить резервную копию текущего PEQ в рабочем инструменте. Остановить Trivium и другие приложения, управляющие DAC. Подключить FreeDSP Mini. Для первого опыта снять наушники или выключить усилитель.
2. Открыть Hub Mobile. Не включать переключатель «Запись». Кнопка USB выводит интерфейсы и endpoints. Кнопка «Лог» показывает и копирует журнал. Если сайт отображается плохо — «ПК» переключает desktop user-agent; ↻ обновляет страницу.
3. Нажать Start connecting на сайте, подтвердить локальный запрос и системное USB-разрешение. Мост реализует requestDevice/getDevices/open/close/sendReport и inputreport.
4. В журнале ожидаются `HID IF …`, `HID открыт …`, затем TX и RX, например запрос версии начинается `4B 80 0C`. Реальные поля, порядок запросов и доступность чтения зависят от сайта/прошивки. Ошибки или блокировка неизвестной команды не означают, что USB неисправен.
5. Скопировать журнал (Лог → Копировать) и сообщить, что отображается на странице. Не требуется слать серийный номер, аккаунт или токены. Проверить, что обычное воспроизведение продолжает работать.
6. **Не включать запись при первом тесте.** Она опциональна и экспериментальна. После подтверждения чтения, резервного копирования и при низкой громкости можно разрешить только известные команды PEQ и Gain. Перезагрузка страницы или отключение USB сбрасывает разрешение. Запись feature reports, неизвестные категории и команды обновления прошивки блокируются. Приложение не делает бэкап автоматически. Из-за непроверенной аппаратной совместимости даже разрешённая запись не гарантирует корректный звук или восстановление.

## Ограничения

- Поддержка конкретно FreeDSP Mini; при нескольких устройствах с тем же VID/PID выбирается первое. USB HID интерфейс выбирается по дескриптору и Report ID 0x4B, либо по единственному HID-интерфейсу, если дескриптор недоступен. Аудиоинтерфейсы не захватываются. При конфликте с драйвером используется claimInterface(force=true) только для HID.
- 64 байта на USB включая ID, данные WebHID без ID. Interrupt OUT (либо SET_REPORT, если OUT отсутствует), Interrupt IN. Протокол ещё не проверен на реальном Mini. Фильтрация неизвестной usage приблизительная, collections неполные; это не универсальная реализация WebHID. Feature write намеренно не реализован. Возможны отличия от требований оригинального сайта.
- По умолчанию разрешены команды категории чтения 0x80 согласно публичному разбору протокола. После ручного разрешения запись ограничена известными командами 1/3/4/9/10/15/35, проверяется базовая структура, но не полный смысл коэффициентов. Официальный сайт может не проверять переполнение коэффициентов. Не использовать для экспериментальной прошивки.
- Оригинальный сайт загружается онлайн. Внешняя навигация заблокирована, только главный фрейм точного HTTPS origin имеет доступ к мосту. Сайт и его скрипты необходимо считать доверенными; серверные изменения могут сломать совместимость. Нет собственного сервера, логинов, аналитики или фоновых сервисов; сам сайт может обращаться к своим сервисам. Журнал локальный, не сохраняется автоматически. Он может содержать сведения сайта — проверять перед отправкой.
- Системный выбор файла подключён к стандартному input[type=file]; экспорт текстовых blob-ссылок до 1 MiB через системный диалог сохранения. Оригинальный импорт/экспорт, Equalizer APO и русский интерфейс сайта пока не подтверждены/не добавлены. Русский язык только в оболочке. Нет самостоятельного редактора PEQ, офлайн-копии, собственной базы АЧХ или OTA.
- Нужен актуальный Android System WebView с DOCUMENT_START_SCRIPT и WEB_MESSAGE_LISTENER. Минимальный Android 9. Установка на Note10+/S24 Ultra не проверялась.
- JS-тест использует mock Native bridge, а не физический ЦАП. Сборка Java/APK не выполнялась в исходной среде: нет Android SDK/Gradle и исходящие загрузки недоступны.

## Структура

- `app/src/main/java/dev/hubmobile/MainActivity.java` — USB Host, WebView, журнал, управление доступом, файловые диалоги.
- `app/src/main/assets/hid.js` — подмена navigator.hid до загрузки страницы.
- `tests/bridge.test.js` — тесты Node.js (`node tests/bridge.test.js`).
- `.github/workflows/build.yml` — сборка debug APK.

## Источники технических сведений

- https://developer.android.com/reference/androidx/webkit/WebViewCompat
- https://developer.android.com/develop/connectivity/usb/host
- https://github.com/MiyukiVigil/Hub_Moon/blob/main/moondrop_hub_reverse_engineering.md — независимый разбор протокола, подтверждённый автором на DAWN PRO2, не на Mini.

Moondrop — обозначение производителя, приложение не аффилировано с ним.
