# Задача 02.11 — Первоначальная настройка дневной цели и режим наблюдения

Дата: 18.11.2026. Статус: реализована; `testDebugUnitTest` и `assembleDebug` — PASS. Эмулятор не запускался по указанию пользователя. APK подготовлен для проверки: `artifacts/task02.11/DayBalance-task02.11-ONBOARDING.apk`.

## 1. Что реализовано

- При первом запуске вместо главного экрана показывается первоначальная настройка с вопросом «Сколько обычной воды вы примерно выпиваете за день?».
- Доступны два варианта:
  - «Указать количество» — появляется поле ввода миллилитров;
  - «Не знаю» — сохраняется режим наблюдения и сразу открывается главный экран.
- Ввод миллилитров проверяется существующей функцией `validateWaterAmountMl`: пустое значение, ноль, отрицательное число, дробное число, буквы и значение больше 2 147 483 647 мл отклоняются с сообщением.
- Введённое положительное значение сохраняется через существующий `WaterGoalRepository` как первая дневная цель. По правилу задачи 02.9 первая цель начинает действовать сегодня.
- После успешного сохранения цели в тот же DataStore записывается режим `GOAL`, после чего открывается главный экран.
- При выборе «Не знаю» сохраняется режим `OBSERVATION`; дневная цель не создаётся.
- В режиме наблюдения на «Сегодня» показывается сообщение «Режим наблюдения. Записывайте воду как обычно.». Выпитая вода продолжает учитываться, процент выполнения, полоса прогресса и подсказка по остатку не отображаются.
- Первоначальная настройка выполняется один раз. Выбранный режим сохраняется после перезапуска, поэтому повторный запуск сразу открывает главный экран.
- Пользователи, у которых дневная цель была установлена до появления настройки, определяются по непустой истории целей. Для них настройка не показывается; режим `GOAL` только дописывается в DataStore. Записи воды, питания, веса, история целей и настройки не изменяются.
- Схема Room и миграции не менялись, новых механизмов хранения целей нет.
- Экран оформлен на Material 3 (Scaffold, кнопки, OutlinedTextField, текст Material 3) и использует существующую тему приложения; проверены светлая и тёмная конфигурации.
- Автоматическое завершение наблюдения, среднее за три дня, прогрессия, изменение формул воды, питание и вес не реализовывались.

## 2. Файлы

Созданы:

- `app/src/main/java/com/example/daybalance/domain/water/WaterTrackingMode.kt` — режимы `GOAL` и `OBSERVATION`.
- `app/src/main/java/com/example/daybalance/ui/onboarding/OnboardingViewModel.kt` — запуск приложения, миграция существующих пользователей, ввод и проверка цели, сохранение наблюдения.
- `app/src/main/java/com/example/daybalance/ui/onboarding/OnboardingScreen.kt` — экран первоначальной настройки и экран загрузки.
- `app/src/main/java/com/example/daybalance/ui/navigation/DayBalanceRoot.kt` — выбор между загрузкой, настройкой и основной навигацией.
- `app/src/test/java/com/example/daybalance/ui/onboarding/OnboardingViewModelTest.kt` — 9 unit-сценариев запуска и сохранения.
- `app/src/test/java/com/example/daybalance/OnboardingUiTest.kt` — 5 UI-сценариев первого запуска, включая светлую тему.
- `app/src/test/java/com/example/daybalance/ExistingUserSkipsOnboardingUiTest.kt` — UI-сценарий существующего пользователя с целью, водой и нестандартным объёмом стакана.
- `docs/tasks/TASK_02.11.md` — этот отчёт.
- `artifacts/task02.11/` — журнал финальной проверки, XML-отчёты, APK и результаты проверки APK.

Изменены:

- `app/src/main/java/com/example/daybalance/MainActivity.kt` — запуск `DayBalanceRoot` вместо сразу `DayBalanceApp`.
- `app/src/main/java/com/example/daybalance/data/preferences/AppSettingsStore.kt` — Flow и сохранение режима воды в существующем DataStore `app_settings`.
- `app/src/main/java/com/example/daybalance/data/local/dao/DailyWaterGoalDao.kt` — чтение самой ранней цели для определения существующего пользователя.
- `app/src/main/java/com/example/daybalance/data/repository/WaterGoalRepository.kt` — `hasAnyGoal()` без записи в базу.
- `app/src/main/java/com/example/daybalance/ui/today/TodayViewModel.kt` — режим наблюдения в состоянии экрана и скрытие прогресса в этом режиме.
- `app/src/main/java/com/example/daybalance/ui/today/TodayScreen.kt` — сообщение режима наблюдения на главном экране.
- `app/src/main/res/values/strings.xml` — тексты настройки, наблюдения и ошибок.
- `app/src/test/java/com/example/daybalance/AppTestState.kt` — сброс режима для имитации чистого первого запуска; по умолчанию существующие тесты стартуют с завершённой настройкой.
- `app/src/test/java/com/example/daybalance/NavigationUiTest.kt` — подготовка завершённой настройки перед проверками навигации.
- `app/src/test/java/com/example/daybalance/data/preferences/AppSettingsStoreTest.kt` — 4 теста хранения режима и переоткрытия DataStore.
- `app/src/test/java/com/example/daybalance/ui/today/TodayViewModelTest.kt` — 1 сценарий воды в режиме наблюдения и скрытия прогресса.
- `app/src/test/java/com/example/daybalance/ui/settings/WaterSettingsViewModelTest.kt` — обновление тестового DAO под новый метод чтения истории.
- `README.md`, `docs/PROJECT_STRUCTURE.md` — актуальное состояние проекта.

## 3. Как сохраняется выбранный режим

Используется существующий DataStore `app_settings` и `AppSettingsStore`:

```text
water_tracking_mode = GOAL | OBSERVATION
```

- Отсутствие ключа означает, что первоначальная настройка ещё не завершена.
- Режим записывается в том же DataStore, где хранятся объёмы стакана и глотка; второй DataStore не создавался.
- При вводе количества сначала сохраняется первая дневная цель в Room, затем режим `GOAL` в DataStore. Если запись режима не удалась, экран остаётся открытым с сообщением об ошибке; повторное сохранение не создаёт вторую цель, потому что для сегодняшнего дня уже действует та же цель.
- При выборе «Не знаю» записывается только `OBSERVATION`; таблица `daily_water_goals` не изменяется.
- При запуске `DayBalanceRoot` наблюдает Flow режима. Если ключ есть, сразу показывается основная навигация. Если ключа нет, проверяется наличие любой исторической цели:
  - цель найдена — пользователь считается существующим, показывается главный экран, режим `GOAL` дописывается как маркер;
  - цели нет — показывается первоначальная настройка.
- Ошибка чтения истории целей не приводит к показу настройки поверх потенциально существующих данных: экран остаётся в состоянии загрузки.
- Схема Room не менялась, миграция не требуется. База остаётся версии 3.

## 4. Интерфейс

Первый экран:

- заголовок `DayBalance` цветом `primary`;
- вопрос «Сколько обычной воды вы примерно выпиваете за день?» стилем `headlineSmall`;
- кнопка «Указать количество» и кнопка «Не знаю»;
- после выбора количества — поле «Количество воды, мл», кнопка «Сохранить», «Назад» и сообщение об ошибке при неверном значении.

Главный экран в режиме наблюдения:

- карточка `secondaryContainer` с сообщением «Режим наблюдения. Записывайте воду как обычно.»;
- обычная карточка воды с фактическим объёмом и быстрыми кнопками;
- нет процента, полосы прогресса и подсказки по остатку.

Тёмная тема проверена конфигурацией Robolectric по умолчанию (`night`), светлая — отдельными тестами `notnight` для настройки и основного экрана.

## 5. Проверки

Фактически выполнен полный чистовой прогон:

```powershell
$env:JAVA_HOME="$env:USERPROFILE/.jdks/temurin-17"
./gradlew.bat clean testDebugUnitTest assembleDebug --no-build-cache --rerun-tasks --console=plain
```

PASS, `BUILD SUCCESSFUL in 1m 17s`, 46 задач выполнено.

Затем повторно выполнены тесты и сборка после правки UI-теста:

```powershell
./gradlew.bat testDebugUnitTest assembleDebug --rerun-tasks --console=plain
```

PASS, `BUILD SUCCESSFUL in 1m 15s`, 45 задач выполнено. Журнал: `artifacts/task02.11/final-verification.log`.

Итог: **192 теста, 0 failures, 0 errors, 0 skipped** (26 XML-наборов). Новые сценарии по задаче — 20:

| Набор | Тестов | Что проверяет |
|---|---:|---|
| `OnboardingViewModelTest` (новый) | 9 | первый запуск, существующая цель, 750 мл, неверные значения, наблюдение без цели, сохранённый режим после пересоздания, ошибки сохранения и повтор, возврат к выбору |
| `OnboardingUiTest` (новый) | 5 | первый экран и два варианта, 750 мл и перезапуск, отклонение неверных значений, наблюдение + добавление воды + перезапуск, светлая тема |
| `ExistingUserSkipsOnboardingUiTest` (новый) | 1 | существующая цель и 250 мл воды открывают «Сегодня» без настройки; объём стакана 400 мл сохраняется |
| `AppSettingsStoreTest` (+4) | 8 | отсутствие режима до настройки, сохранение `GOAL`/`OBSERVATION`, очистка, сохранение после переоткрытия DataStore |
| `TodayViewModelTest` (+1) | 35 | наблюдение записывает воду и не показывает прогресс даже при устаревшей строке цели |

Соответствие обязательным проверкам:

1. Новый пользователь видит настройку — `OnboardingUiTest.freshUserSeesInitialSetupWithTwoChoices`, `OnboardingViewModelTest.freshInstallShowsOnboardingAndHasNoGoal`.
2. Ввод 750 мл создаёт цель 750 мл — `OnboardingUiTest.entering750SetsTodaysGoalAndRestartSkipsOnboarding`, `OnboardingViewModelTest.saving750SetsTodaysGoalAndOpensTheMainScreen`.
3. Пустые, нулевые, отрицательные и некорректные значения отклоняются — `OnboardingViewModelTest.invalidGoalValuesAreRejectedWithoutSaving`, `OnboardingUiTest.invalidValuesAreRejectedAndDoNotCompleteSetup`.
4. После перезапуска настройка не появляется — `OnboardingUiTest.entering750SetsTodaysGoalAndRestartSkipsOnboarding` (пересоздание Activity), `OnboardingViewModelTest.savedModeSkipsOnboardingAfterRecreation`, `AppSettingsStoreTest.trackingModeSurvivesDataStoreReopen`.
5. «Не знаю» сохраняет наблюдение без цели — `OnboardingViewModelTest.unknownChoiceStoresObservationModeWithoutAGoal`, `OnboardingUiTest.unknownChoiceStartsObservationAndWaterCanBeRecorded`; напрямую проверено, что в `daily_water_goals` нет строки на сегодня.
6. В наблюдении добавление воды работает — `OnboardingUiTest.unknownChoiceStartsObservationAndWaterCanBeRecorded` (350 мл через быструю кнопку), `TodayViewModelTest.observationModeRecordsWaterAndHidesGoalProgress`.
7. Пользователи с уже установленной целью не проходят настройку, данные сохраняются — `OnboardingViewModelTest.existingGoalSkipsOnboardingAndStoresGoalMode`, `ExistingUserSkipsOnboardingUiTest.existingGoalAndWaterOpenTodayWithoutSetupAndKeepSavedSettings`.
8. Светлая и тёмная темы — тёмная конфигурация класса по умолчанию, `OnboardingUiTest.initialSetupWorksInLightTheme` и существующие UI-тесты светлой темы.
9. Unit-тесты — PASS, 192/192.
10. `assembleDebug` — PASS.
11. Запуск на эмуляторе — не выполнялся по указанию пользователя; APK передан для ручной проверки.

## 6. Сборка и APK

APK: `artifacts/task02.11/DayBalance-task02.11-ONBOARDING.apk`

Размер: 11 041 516 байт.

SHA-256: `8C2CC77DA84E2644868E5077FAD8B9B6D1F65A582DDCCDE044813631CAFDA10A`

Проверки APK:

- `aapt2 dump badging`: пакет `com.example.daybalance`, версия `0.1.0`, minSdk 26, targetSdk 36, activity `com.example.daybalance.MainActivity`.
- `aapt2 dump resources`: присутствуют `onboarding_question`, `onboarding_enter_amount`, `onboarding_unknown`, `onboarding_amount_label`, `onboarding_save`, `onboarding_save_failed`, `observation_mode_message`.
- `apksigner verify --verbose`: `Verifies`, подпись APK Signature Scheme v2, отладочный сертификат.

Журналы: `final-verification.log`, `aapt2-badging.txt`, `aapt2-resources.txt`, `apksigner-verify.txt`; XML-отчёты: `TEST-*.xml`.

Единственное сообщение сборки — штатное предупреждение debug-сборки о невозможности strip `libandroidx.graphics.path.so` и `libdatastore_shared_counter.so`; библиотеки упакованы как есть.

## 7. Ручная проверка

Эмулятор и физическое устройство не запускались по указанию пользователя. Скриншоты не создавались. Поведение интерфейса проверено Compose UI-тестами Robolectric в тёмной и светлой конфигурациях, включая пересоздание Activity и добавление воды в наблюдении.

## 8. Известные ограничения

- Среднее потребление за три дня, автоматическое завершение наблюдения и прогрессия не реализованы — по ограничениям задачи; режим `OBSERVATION` остаётся активным и после трёх дней.
- В режиме наблюдения на карточке воды остаётся существующая кнопка «Установить цель» и доступ к настройкам воды. Если вручную сохранить цель из настроек, прогресс всё равно скрыт, пока режим наблюдения не завершён; отдельного перехода из наблюдения в этой задаче нет.
- Проверка выполнена только unit/UI-тестами Robolectric; установка APK и визуальная оценка на эмуляторе не выполнялись по указанию пользователя.
- Реальный переход через полночь, смена часового пояса и поведение на физическом устройстве не проверялись.

## 9. Вопросы

Вопросов, требующих согласования, нет. Задачу 02.12 не начинал.
