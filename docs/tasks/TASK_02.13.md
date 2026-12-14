# Задача 02.13 — Фиксированная прогрессия дневной цели

Дата: 22.11.2026. Статус: реализована; `testDebugUnitTest` и `assembleDebug` — PASS. Эмулятор не запускался по указанию пользователя. APK подготовлен для проверки: `artifacts/task02.13/DayBalance-task02.13-FIXED-PROGRESSION.apk`.

## 1. Что реализовано

- Добавлена автоматическая фиксированная прогрессия дневной цели воды:
  `Goal = min(MaxGoal, BaseGoal + Step × floor(DayIndex / PeriodDays))`.
- `DayIndex` начинается с нуля в первый день действия конфигурации. Дни 1–7 сохраняют базовую цель, день 8 начинает следующий период и т. д.
- Значения по умолчанию: шаг 250 мл, период 7 дней, максимум 2000 мл. Шаг может быть равен 0; период обязан быть положительным целым; максимум не может быть меньше базовой цели.
- Цель увеличивается независимо от выполнения нормы, не переносится недопитая вода и не превышает максимум. При шаге 0 и после достижения максимума дальнейшего увеличения нет.
- На экране «Настройки воды» появился раздел «Прогрессия»:
  - текущая дневная цель;
  - шаг увеличения;
  - длительность периода;
  - максимальная цель;
  - дата следующего увеличения, когда оно возможно;
  - понятные ошибки для пустых, нечисловых, дробных, отрицательных и слишком больших значений, а также для максимума ниже цели.
- Изменение цели или любого параметра прогрессии применяется со следующего учётного дня. Новая цель становится базовой, отсчёт периода начинается заново. Сегодняшние и прошлые цели не перезаписываются.
- Если меняются только параметры, базой новой конфигурации остаётся действующая сегодня цель. Если меняется только цель, параметры сохраняются, но период начинается заново.
- Фактическая цель каждого прошедшего дня сохраняется отдельной строкой. История конфигураций прогрессии хранится отдельно и не переписывает прошлые конфигурации.
- При открытии приложения после пропущенных дней недостающие дневные цели восстанавливаются транзакционно и идемпотентно. Повторный запуск или повторный расчёт не увеличивает цель второй раз.
- В режиме `OBSERVATION` прогрессия не создаётся и не выполняется. После выбора первой цели прогрессия начинается с этой цели и этого дня.
- Для установки, существующей до появления прогрессии, конфигурация создаётся в день обновления от текущей действующей цели. Прошлые дни не пересчитываются, чтобы не переписывать историю. Ранее запланированная будущая цель сохраняется как первая отложенная конфигурация.
- Карточка воды на «Сегодня» автоматически получает новую цель, прогресс, остаток и подсказку «стаканы и глотки» после увеличения, в том числе при переходе через полночь с открытым экраном.
- Room обновлён до версии 4. Миграция 3 → 4 добавляет таблицу `progression_configs` и сохраняет события питания, записи воды и историю дневных целей.

Не реализовывались: адаптивная прогрессия, отдельный режим паузы, серии, напоминания о воде, статистика, вес, настраиваемое время начала учётного дня и другие несвязанные функции.

## 2. Файлы

Созданы:

- `app/src/main/java/com/example/daybalance/domain/progression/ProgressionConfig.kt` — модель конфигурации, значения по умолчанию, формула с защитой от переполнения, дата следующего увеличения и проверка ввода.
- `app/src/main/java/com/example/daybalance/data/local/entity/ProgressionConfigEntity.kt` — Room-сущность истории конфигураций и преобразования в доменную модель.
- `app/src/test/java/com/example/daybalance/domain/progression/ProgressionConfigTest.kt` — 21 unit-сценарий формулы, границ, максимума, шага 0, периода 1, дат, переполнения и валидации.
- `app/src/test/java/com/example/daybalance/data/local/ProgressionDaoTest.kt` — 14 сценариев DAO: инициализация, пропущенные дни, идемпотентность, история, отложенные изменения, наблюдение, границы месяца/года и DST, большие значения.
- `app/src/test/java/com/example/daybalance/data/local/FakeDailyWaterGoalDao.kt` — общий in-memory DAO для ViewModel-тестов.
- `docs/tasks/TASK_02.13.md` — этот отчёт.
- `artifacts/task02.13/` — APK, XML-отчёты тестов, журнал сборки и проверки APK.

Изменены:

- `app/src/main/java/com/example/daybalance/data/local/AppDatabase.kt` — версия 4, миграция 3 → 4, регистрация сущности и миграции.
- `app/src/main/java/com/example/daybalance/data/local/dao/DailyWaterGoalDao.kt` — чтение конфигураций, транзакционные `ensureProgression`, `setInitialGoalWithProgression`, `scheduleProgressionChange`; сохранён совместимый `setGoal`.
- `app/src/main/java/com/example/daybalance/data/repository/WaterGoalRepository.kt` — API чтения прогрессии, восстановления, начальной цели с параметрами и отложенного изменения.
- `app/src/main/java/com/example/daybalance/ui/onboarding/OnboardingViewModel.kt` — первая цель создаётся вместе с прогрессией по умолчанию.
- `app/src/main/java/com/example/daybalance/ui/today/TodayViewModel.kt` — идемпотентное восстановление прогрессии перед наблюдением цели за день; в `OBSERVATION` не выполняется.
- `app/src/main/java/com/example/daybalance/ui/settings/WaterSettingsViewModel.kt` — поля и проверка параметров прогрессии, дата следующего увеличения, отложенное сохранение, переход из наблюдения, обновление после смены суток.
- `app/src/main/java/com/example/daybalance/ui/settings/WaterSettingsScreen.kt` — раздел «Прогрессия», поля шага/периода/максимума, ошибки, дата следующего увеличения и сообщения о сохранении.
- `app/src/main/res/values/strings.xml` — русские тексты прогрессии, ошибок и отложенных изменений.
- `app/src/test/java/com/example/daybalance/data/local/AppDatabaseMigrationTest.kt` — миграция 3 → 4 и fixture версии 3 с целями и водой.
- `app/src/test/java/com/example/daybalance/ui/settings/WaterSettingsViewModelTest.kt` — 13 новых сценариев прогрессии и полуночи.
- `app/src/test/java/com/example/daybalance/ui/today/TodayViewModelTest.kt` — 6 новых сценариев автоматического увеличения и истории.
- `app/src/test/java/com/example/daybalance/WaterSettingsUiTest.kt` — 4 UI-сценария прогрессии и прокрутка формы до кнопки сохранения.
- `app/src/test/java/com/example/daybalance/WaterGoalHintUiTest.kt`, `WaterPortionsUiTest.kt`, `ObservationUiTest.kt` — прокрутка полей и кнопки сохранения после роста формы.
- `app/src/test/java/com/example/daybalance/ui/onboarding/OnboardingViewModelTest.kt` — использование общего fake DAO и проверка прогрессии по умолчанию у первой цели.
- `README.md`, `docs/PROJECT_STRUCTURE.md` — актуальное состояние проекта.

## 3. Хранение и правила расчёта

В Room добавлена таблица:

```text
progression_configs
  effective_from_epoch_day  INTEGER PRIMARY KEY
  base_goal_ml              INTEGER
  step_ml                   INTEGER
  period_days               INTEGER
  max_goal_ml               INTEGER
```

- `daily_water_goals` остаётся таблицей фактических целей по дням. Новая строка создаётся только для дня, у которого ещё нет строки; существующие дни не обновляются.
- Конфигурация действует с указанного локального epoch-дня. Новая конфигурация всегда начинает новый период.
- Восстановление пропущенных дней идёт от последней сохранённой цели до сегодняшнего дня. Последняя строка цели одновременно служит маркером уже восстановленных дней, поэтому повторный запуск не создаёт дубликаты и не увеличивает цель повторно.
- Изменения из настроек удаляют и заменяют только будущие цели и конфигурации начиная со следующего дня. Сегодняшняя и прошлые строки не изменяются.
- Начальная цель после наблюдения действует сегодня и заменяет сегодняшние и будущие строки, не трогая прошлые дни.
- Для существующей истории без конфигурации база берётся из действующей цели на день обновления; это осознанно не пересчитывает прошлые дни. Если уже была цель на будущий день, она сохраняется как отложенная конфигурация.
- Формула использует `BigInteger`, поэтому произведение шага на индекс дня и сумма не переполняют `Long`; результат всегда ограничен максимумом.
- Дата следующего увеличения не показывается при шаге 0 и после достижения максимума. Для отложенной конфигурации она считается от её собственного первого дня.
- Вода и её история прогрессией не изменяются.

## 4. Интерфейс

Раздел «Прогрессия» на экране «Настройки воды»:

- описание автоматического увеличения и отложенного применения;
- поле «Дневная цель, мл»;
- поле «Шаг увеличения, мл»;
- поле «Длительность периода, дней»;
- поле «Максимальная цель, мл»;
- «Следующее увеличение: дд.мм.гггг», когда увеличение возможно;
- ошибки полей с пояснением, что именно неверно;
- сообщение об уже запланированной цели;
- отдельные сообщения после сохранения: цель установлена сейчас, новая цель начнёт действовать с даты, изменения прогрессии начнут действовать с даты.

Форма прокручивается; на экранах 360×800 и 320×640 кнопка сохранения доступна после прокрутки. Светлая и тёмная темы используют существующую тему Material 3.

## 5. Проверки

Фактически выполнен полный чистовой прогон:

```powershell
$env:JAVA_HOME="$env:USERPROFILE/.jdks/temurin-17"
./gradlew.bat clean testDebugUnitTest assembleDebug --no-build-cache --rerun-tasks --console=plain
```

PASS, `BUILD SUCCESSFUL in 1m 44s`.

После добавления проверки прогрессии по умолчанию в онбординге повторно выполнен `testDebugUnitTest` — PASS, `BUILD SUCCESSFUL in 1m`.

Итог: **294 теста, 0 failures, 0 errors, 0 skipped** (30 XML-наборов).

| Набор | Тестов | Что проверяет |
|---|---:|---|
| `ProgressionConfigTest` (новый) | 21 | дни 1–7, день 8, день 15, максимум, шаг 0, период 1, независимость от выполнения, дата следующего увеличения, месяц/год, DST, переполнение, валидация |
| `ProgressionDaoTest` (новый) | 14 | инициализация от существующей цели, 10 пропущенных дней, повторные запуски, история, отложенная цель, смена периода, шаг 0, максимум, период 1, граница периода, месяц/год, DST, большие значения, вода не меняется |
| `TodayViewModelTest` | 54 (+6) | автоматическое увеличение, повторное открытие без двойного увеличения, 10 пропущенных дней, наблюдение, полночь с открытым экраном, сохранение истории воды, обновление цели/прогресса/подсказки |
| `WaterSettingsViewModelTest` | 32 (+13) | значения по умолчанию, автоматическое увеличение, идемпотентность, отложенные параметры, новая база периода, шаг 0, максимум, ошибки, наблюдение, полночь, сохранение только объёмов |
| `WaterSettingsUiTest` | 13 (+4) | раздел «Прогрессия», дата следующего увеличения, ошибки полей, отложенное изменение, шаг 0, прокрутка формы |
| `AppDatabaseMigrationTest` | 3 (+1) | миграция 3 → 4 сохраняет воду и цели и создаёт таблицу конфигураций |

Соответствие сценариям задачи:

1. Дни 1–7, день 8, день 15: `ProgressionConfigTest.firstSevenDaysKeepTheBaseGoal`, `eighthDayStartsTheSecondPeriod`, `fifteenthDayStartsTheThirdPeriod`.
2. Максимум: `ProgressionConfigTest.goalStopsAtTheMaximum`, `ProgressionDaoTest.goalStopsAtTheMaximum`.
3. Шаг 0: `ProgressionConfigTest.zeroStepNeverIncreasesTheGoal`, `ProgressionDaoTest.zeroStepStopsTheProgression`, `WaterSettingsViewModelTest.zeroStepStopsProgressionAndHidesTheNextIncrease`, `WaterSettingsUiTest.zeroStepStopsProgressionAndHidesTheNextIncrease`.
4. Период 1: `ProgressionConfigTest.oneDayPeriodIncreasesEveryDay`, `ProgressionDaoTest.periodOfOneDayIncreasesEveryDay`.
5. 10 пропущенных дней: `ProgressionDaoTest.tenMissedDaysAreMaterializedAndRepeatedRunsAreIdempotent`, `TodayViewModelTest.tenMissedDaysAreAppliedWhenTheAppOpens`.
6. Невыполненная цель: `ProgressionConfigTest.completionDoesNotAffectTheFormula`, `TodayViewModelTest.automaticProgressionIncreaseUpdatesGoalProgressAndHint` (цель увеличивается при 0 выпитой воды).
7. История не переписывается: `ProgressionDaoTest.existingGoalStartsProgressionTodayWithoutRewritingHistory`, `scheduledChangeStartsANewPeriodTomorrowAndKeepsHistory`, `TodayViewModelTest.progressionIncreaseKeepsWaterHistoryUnchanged`.
8. Применение со следующего дня: `ProgressionDaoTest.scheduledChangeStartsANewPeriodTomorrowAndKeepsHistory`, `WaterSettingsViewModelTest.changingOnlyStepSchedulesItForTomorrowAndRestartsThePeriod`, `WaterSettingsUiTest.changingProgressionParametersSchedulesTomorrowAndShowsPendingChange`.
9. Перезапуск на границе периода: `ProgressionDaoTest.restartAtThePeriodBoundaryDoesNotIncreaseTwice`, `TodayViewModelTest.openingTodayAgainDoesNotIncreaseTheGoalTwice`.
10. Наблюдение: `ProgressionDaoTest.noGoalMeansNoProgressionConfiguration`, `TodayViewModelTest.observationModeDoesNotCreateAProgressionConfiguration`, `WaterSettingsViewModelTest.observationDoesNotCreateProgressionUntilAGoalIsChosen`.
11. Граница месяца/года: `ProgressionConfigTest.monthAndYearBoundariesUseCalendarDays`, `ProgressionDaoTest.monthAndYearBoundaryIsHandledByEpochDays`.
12. Полночь с открытым экраном: `TodayViewModelTest.nextDayBoundaryAppliesProgressionWhileTheScreenIsOpen`, `WaterSettingsViewModelTest.midnightSaveRefreshesTheAutomaticallyIncreasedGoal`.
13. Большие значения: `ProgressionConfigTest.hugeValuesAreCappedInsteadOfOverflowing`, `ProgressionDaoTest.hugeGoalsAreCappedWithoutOverflow`.
14. DST: `ProgressionConfigTest.dstTransitionDoesNotChangeTheDayIndex`, `ProgressionDaoTest.dstBoundaryIsHandledByCalendarDays`.
15. Миграция: `AppDatabaseMigrationTest.migration3To4KeepsGoalsAndCreatesProgressionTable`.

Дополнительно проверены отложенная цель старой версии, отсутствие перезаписи будущих целей при сохранении только объёмов, ошибки ввода шага/периода/максимума, отсутствие частичного сохранения объёмов при неверной прогрессии и сохранение записей воды при миграции и увеличении цели.

## 6. Сборка и APK

APK: `artifacts/task02.13/DayBalance-task02.13-FIXED-PROGRESSION.apk`

Размер: 11 122 616 байт.

SHA-256: `55D2ED5114E2928B0D285B04BB4BD4343E4B32908B0D2A07AE9D6C6B37146130`

Проверки APK:

- `aapt2 dump badging`: пакет `com.example.daybalance`, версия `0.1.0`, minSdk 26, targetSdk 36, activity `com.example.daybalance.MainActivity`.
- `aapt2 dump resources`: присутствуют строки `water_settings_progression_title`, `water_settings_step_label`, `water_settings_period_label`, `water_settings_max_label`, `water_settings_next_increase`, `water_settings_saved_progression_scheduled`.
- `apksigner verify --verbose`: `Verifies`, подпись APK Signature Scheme v2, отладочный сертификат.

Журналы: `final-verification.log`, `aapt2-badging.txt`, `aapt2-progression-resources.txt`, `apksigner-verify.txt`; XML-отчёты: `TEST-*.xml`.

## 7. Ручная проверка

Эмулятор и физическое устройство не запускались по указанию пользователя. Скриншоты не создавались. Поведение проверено unit- и Compose UI-тестами Robolectric в тёмной и светлой конфигурациях, включая прокрутку формы, ошибки полей, отложенное сохранение, автоматическое увеличение и переход через полночь. Установка APK и визуальная оценка не выполнялись.

## 8. Известные ограничения

- Для истории целей, созданной до задачи 02.13, прогрессия начинается от действующей цели в день обновления. Прошлые дни не пересчитываются, чтобы не переписывать фактически действовавшие цели. Если до обновления уже была цель на будущий день, она сохраняется как первая отложенная конфигурация.
- Настраиваемое время начала учётного дня (задача 17) ещё не реализовано. Сейчас учётный день — локальный календарный день, поэтому изменения прогрессии вступают в силу со следующего календарного дня.
- Сохранение объёмов воды (DataStore) и прогрессии (Room) не является одной транзакцией между двумя хранилищами. При редком отказе Room после успешной записи объёмов интерфейс сообщает об ошибке сохранения, но объёмы могут остаться обновлёнными; цель и история при этом не перезаписываются частично благодаря транзакции Room.
- При смене часового пояса границы учётных дней определяются текущей зоной приложения, как и в предыдущих задачах. Прогрессия хранится по локальным epoch-дням и сама по себе зону не пересчитывает; отдельные исторические границы дня не сохраняются.
- Проверка выполнена unit/UI-тестами Robolectric; поведение на реальном устройстве, установка APK и системные жесты не проверялись.

## 9. Вопросы

Вопросов, требующих согласования, нет. Задачу 02.14 не начинал.
