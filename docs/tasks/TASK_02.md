# Задача 02 — Каркас навигации и темы

Дата: 14.11.2026. Статус: реализована, проверки PASS; ожидает проверки пользователем.

## Реализация

- Navigation Compose 2.9.0 и нижняя панель Material 3: «Сегодня», «История», «Вес», «Статистика», «Настройки».
- Старт — «Сегодня». `popUpTo(today)` и `launchSingleTop` оставляют в стеке только старт и выбранный раздел. Системная «Назад» возвращает на «Сегодня» из любого другого раздела.
- Каждый экран — отдельный Composable в соответствующем пакете. На экранах заголовки и сообщение «Раздел находится в разработке».
- В настройках доступны радио-переключатели «Система», «Светлая», «Тёмная». По умолчанию — «Система»; `isSystemInDarkTheme` отслеживает Android.
- Выбор темы находится в `MainActivity` выше навигации: `rememberSaveable` сохраняет его при переходах и пересоздании Activity. Постоянного хранилища нет; новый холодный запуск — системная тема.
- Цвета значков системных панелей синхронизированы с темой. Контент учитывает системные отступы; экраны прокручиваются. Подписи нижней панели — 10 sp без дополнительного межбуквенного интервала, чтобы пять полных названий помещались на ширине 320 dp.
- Room, DAO, DataStore, бизнес-логика, первоначальная настройка, уведомления и сервер не добавлены.

## Файлы

Изменены:

- `app/build.gradle.kts` — Navigation Compose и базовые Material Icons.
- `app/src/main/java/com/example/daybalance/MainActivity.kt` — состояние темы и запуск навигации.
- `app/src/main/res/values/strings.xml` — русские строки.
- `README.md`, `docs/PROJECT_STRUCTURE.md`, `docs/TASKS.md` — актуальный статус и поведение.

Фактическое дерево новых исходников (от `app/src/main/java/com/example/daybalance/ui/`):

```text
components/
└── PlaceholderScreen.kt
history/
└── HistoryScreen.kt
navigation/
└── DayBalanceApp.kt
settings/
└── SettingsScreen.kt
statistics/
└── StatisticsScreen.kt
theme/
└── ThemeMode.kt
today/
└── TodayScreen.kt
weight/
└── WeightScreen.kt
```

Новые документы и проверочные артефакты:

```text
docs/tasks/TASK_02.md
artifacts/task02/
├── assembleDebug.log
├── check_device.py
├── cold-start-system.png
├── cold-start-system.xml
├── crash.log
├── dark-after-navigation.png
├── dark-after-navigation.xml
├── dark-landscape.png
├── dark-landscape.xml
├── dark-system-light.png
├── dark-system-light.xml
├── device.log
├── diagnostic.png
├── diagnostic.xml
├── explicit-dark.png
├── explicit-dark.xml
├── explicit-light.png
├── explicit-light.xml
├── light-history.png
├── light-history.xml
├── results.json
├── small-today.png
├── small-today.xml
├── system-dark.png
├── system-dark.xml
├── system-light.png
├── system-light.xml
├── system-restored-light.png
└── system-restored-light.xml
```

Существующий `ui/theme/Theme.kt` с двумя палитрами переиспользован без изменений.

## Сборка

Фактически выполнено (PowerShell, JDK `$env:USERPROFILE/.jdks/temurin-17`):

```powershell
$env:JAVA_HOME="$env:USERPROFILE/.jdks/temurin-17"
./gradlew.bat assembleDebug --console=plain
```

PASS. Первая сборка — `BUILD SUCCESSFUL in 3m 37s`, 35 задач; содержала предупреждение об устаревшей иконке. Иконка заменена на AutoMirrored. Итоговая сборка — `BUILD SUCCESSFUL in 22s`, 35 задач (4 выполнены, 31 актуальна), без Kotlin-предупреждений; журнал `artifacts/task02/assembleDebug.log`.

Начальный запуск сборки в песочнице не прошёл: запись lock-файла в общий кэш Gradle запрещена. Повтор с разрешением вне песочницы прошёл. Первые подключения ADB в песочнице также блокировались; проверки выполнены вне песочницы.

Установка: `adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk` — PASS (`Success`).
APK: `app/build/outputs/apk/debug/app-debug.apk`.

## Проверки интерфейса

Проверки через ADB/UIAutomator и визуальный просмотр PNG. Это взаимодействие с реально запущенным приложением, без подмены состояния навигации. Физическое устройство не использовалось. Unit-тесты и lint не запускались: изменений бизнес-логики нет.

Эмулятор: `Medium_Phone_API_37.0`, `emulator-5554`, Android 17, API 37, x86_64. Исходный экран 1080 × 2400 px / 420 dpi; для проверки временно выставлены 480 × 800 px / 240 dpi = 320 × 533 dp. После сценария размер, плотность, режим Android и параметры поворота восстановлены.

Фактически выполнено: `python artifacts/task02/check_device.py` — PASS, exit code 0; 16 записей PASS в `artifacts/task02/results.json`. Это сценарные проверки через ADB/UIAutomator; визуальная проверка агентом проведена отдельно по снимкам. Физическое устройство и пользовательская ручная проверка не использовались.

| Сценарий | Результат |
|---|---|
| Холодный старт открывает «Сегодня» | PASS |
| Открыть все пять экранов и проверить заголовок/заглушку | PASS |
| На каждом разделе нажать вкладку повторно два раза; одна «Назад» возвращает на «Сегодня» | PASS |
| Цепочка «История → Вес → Статистика → Настройки → Вес → История»; одна «Назад» возвращает на «Сегодня» | PASS |
| Системный режим: Android светлый → тёмный при открытых настройках | PASS |
| Явная светлая тема при тёмном Android, переход в «Историю» | PASS |
| Явная тёмная тема при светлом Android, переход «Сегодня → Настройки» | PASS |
| Радиокнопка сохраняет выбранную тёмную тему после переходов | PASS |
| Поворот в альбомный режим: тот же раздел и тёмная тема | PASS |
| Возврат в портрет, выбор «Система» восстанавливает светлую тему Android | PASS |
| Force-stop и новый запуск: «Сегодня», затем настройки с выбранным «Система» | PASS |
| Визуально: все подписи внизу на 320 dp помещаются в одну строку; заголовки, радио-переключатели и системные панели читаемы в обеих палитрах | PASS |

Просмотрены `small-today.png`, `system-light.png`, `system-dark.png`, `explicit-light.png`, `explicit-dark.png`, `dark-landscape.png`, `cold-start-system.png`. В альбомном режиме нижняя панель остаётся видна, контент настроек прокручиваемый. Проверка прокрутки жестом и увеличенного системного шрифта отдельно не проводилась.

Во время первых попыток UIAutomator не получил корень интерфейса, затем проверке помешал диалог Android «System UI isn't responding». В `diagnostic.png`/`diagnostic.xml` сохранён этот диалог; DayBalance уже был открыт за ним. Полученный на тот момент `crash.log` AndroidRuntime пуст. В проверочный скрипт добавлены пробуждение, снятие блокировки и повтор после закрытия именно диалога System UI. После восстановления эмулятора весь сценарий прошёл. В итоговом `device.log` оставлена строка восстановления System UI и единичная ошибка получения корня перед успешным повтором; они не скрыты.

Прямое чтение внутреннего стека NavController инструментальным тестом не проводилось. Отсутствие накопления маршрутов подтверждено структурой навигации и описанными пользовательскими сценариями повторов/возврата.

## Ограничения

Постоянное сохранение настроек отложено по условию задачи. Данные не создаются; разделы остаются заглушками. Ошибок DayBalance в проверенных сценариях не обнаружено. Ограничение среды: System UI эмулятора зависал до восстановления; реальное устройство не проверялось. Задача 03 не начата.
