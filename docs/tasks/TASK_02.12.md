# Задача 02.12 — Среднее за наблюдение и установка дневной цели

Дата: 18.11.2026. Статус: реализована; `testDebugUnitTest` и `assembleDebug` — PASS. Эмулятор не запускался по указанию пользователя. APK подготовлен для проверки: `artifacts/task02.12/DayBalance-task02.12-OBSERVATION-AVERAGE.apk`.

## 1. Что реализовано

- В режиме наблюдения на «Сегодня» показывается карточка «Наблюдение за водой» с числом завершённых дней, в которых есть записи.
- Начиная с трёх таких дней показывается среднее потребление и предложение: «Ваше среднее потребление — N мл в день. Установить это значение как дневную цель?».
- Среднее считается только по завершённым локальным календарным дням наблюдения:
  - день, в который выбран вариант «Не знаю», не входит: первый полный день — следующий календарный день;
  - текущий незавершённый день не входит;
  - дни без записей не считаются нулевыми и не уменьшают среднее;
  - записи до начала наблюдения не входят;
  - несколько записей одного дня суммируются;
  - среднее округляется до целого миллилитра (половина — вверх).
- «Установить цель» сохраняет показанное среднее как начальную дневную цель, действующую сегодня, и переводит приложение из `OBSERVATION` в существующий `GOAL`. История воды и старые дневные цели не изменяются.
- «Продолжить наблюдение» скрывает предложение до конца сеанса; кнопка «Предложить цель» возвращает его.
- Если завершённых дней меньше трёх, показываются «Пока недостаточно данных для расчёта», «Продолжить наблюдение» и «Указать цель вручную».
- Ручная цель вводится в диалоге на «Сегодня» или на существующем экране настроек воды. В обоих случаях используется тот же механизм начальной цели: цель действует сегодня, наблюдение завершается, неверные значения отклоняются.
- Расчёт вынесен в доменную функцию и не зависит от Compose и Room; состояние экрана обновляется через существующие Flow/StateFlow. Новых таблиц и миграций Room нет.
- Прогрессия, адаптивные цели, напоминания, питание и вес не реализовывались; формулы добавления воды, стаканов и глотков не менялись.

## 2. Файлы

Созданы:

- `app/src/main/java/com/example/daybalance/domain/water/ObservationAverage.kt` — группировка записей по локальным дням, исключение дня выбора и текущего дня, сумма по дням с записями, округлённое среднее не менее чем за три дня.
- `app/src/test/java/com/example/daybalance/domain/water/ObservationAverageTest.kt` — 12 unit-сценариев расчёта.
- `app/src/test/java/com/example/daybalance/ObservationUiTest.kt` — 8 UI-сценариев наблюдения.
- `docs/tasks/TASK_02.12.md` — этот отчёт.
- `artifacts/task02.12/` — журнал проверки, XML-отчёты, APK и результаты проверки APK.

Изменены:

- `app/src/main/java/com/example/daybalance/data/preferences/AppSettingsStore.kt` — ключ `observation_first_day_epoch_day`, атомарный `startObservation`, очистка при переходе в `GOAL` и при сбросе.
- `app/src/main/java/com/example/daybalance/data/local/dao/DailyWaterGoalDao.kt` — транзакция `setInitialGoal`: удаляет цели с сегодняшнего дня, вставляет цель на сегодня, сохраняет историю.
- `app/src/main/java/com/example/daybalance/data/repository/WaterGoalRepository.kt` — вызов `setInitialGoal`.
- `app/src/main/java/com/example/daybalance/data/repository/WaterRepository.kt` — наблюдение записей воды за диапазон дней.
- `app/src/main/java/com/example/daybalance/ui/onboarding/OnboardingViewModel.kt` — сохранение первого полного дня при выборе «Не знаю»; восстановление отсутствующего дня для режима, сохранённого предыдущей версией.
- `app/src/main/java/com/example/daybalance/ui/today/TodayViewModel.kt` — расчёт среднего в Flow, установка среднего, продолжение наблюдения, диалог ручной цели и ошибки сохранения.
- `app/src/main/java/com/example/daybalance/ui/today/TodayScreen.kt` — карточка наблюдения, диалог ручной цели, новые обработчики.
- `app/src/main/java/com/example/daybalance/ui/settings/WaterSettingsViewModel.kt` — ручная цель в режиме наблюдения действует сегодня и завершает наблюдение; в наблюдении поле цели пустое, устаревшая цель не считается действующей.
- `app/src/main/java/com/example/daybalance/ui/settings/WaterSettingsScreen.kt` — подсказка о завершении наблюдения при сохранении цели.
- `app/src/main/res/values/strings.xml` — тексты наблюдения, среднего, предложения цели, ручного ввода и ошибок.
- `app/src/test/java/com/example/daybalance/ui/today/TodayViewModelTest.kt` — 13 новых сценариев.
- `app/src/test/java/com/example/daybalance/ui/onboarding/OnboardingViewModelTest.kt` — сохранение первого дня и восстановление режима предыдущей версии.
- `app/src/test/java/com/example/daybalance/data/preferences/AppSettingsStoreTest.kt` — 4 сценария хранения и очистки первого дня.
- `app/src/test/java/com/example/daybalance/data/local/DailyWaterGoalDaoTest.kt` — 3 сценария начальной цели после наблюдения.
- `app/src/test/java/com/example/daybalance/ui/settings/WaterSettingsViewModelTest.kt` — 2 сценария ручной цели в наблюдении.
- `app/src/test/java/com/example/daybalance/WaterUiFlowTest.kt` — ожидание появления поля диалога в семантическом дереве (устранение гонки при возросшей сложности экрана).
- `README.md`, `docs/PROJECT_STRUCTURE.md` — актуальное состояние проекта.

## 3. Хранение и правила расчёта

Первый полный день наблюдения хранится в существующем DataStore `app_settings`:

```text
water_tracking_mode = OBSERVATION
observation_first_day_epoch_day = <локальный epochDay следующего дня>
```

- Оба значения записываются одной транзакцией DataStore, поэтому наблюдение не может остаться без известной точки старта.
- При установке цели или при переходе в `GOAL` ключ первого дня удаляется.
- Схема Room не менялась, версия базы остаётся 3. Отдельной таблицы дневной статистики нет.
- Для расчёта читаются существующие `water_entries` за диапазон от начала первого дня до конца текущего дня. Границы дня берутся из общего `DayRange`, записи группируются по локальной зоне часов приложения.
- Записи с нулевым или отрицательным итоговым объёмом не создают день с данными. Такие записи существующей валидацией не создаются, проверка оставлена как защита.
- Среднее: `sum(дневных итогов) / количество завершённых дней с записями`, округление `HALF_UP` до 1 мл. Пока дней меньше трёх, `averageMl = null`, предложение цели не показывается.
- Если первый полный день ещё не наступил, завершённых дней нет; карточка показывает 0 дней и предложение ручной цели.

## 4. Интерфейс

Карточка наблюдения (Material 3, `secondaryContainer`):

- заголовок «Наблюдение за водой»;
- сохранённое сообщение «Режим наблюдения. Записывайте воду как обычно.»;
- «Завершённых дней с записями: N»;
- при N ≥ 3: «Среднее потребление: N мл в день», предложение установить это значение, кнопки «Установить цель» и «Продолжить наблюдение»;
- после «Продолжить наблюдение»: «Наблюдение продолжается. Записывайте воду как обычно.» и кнопка «Предложить цель»;
- при N < 3: «Пока недостаточно данных для расчёта», кнопки «Указать цель вручную» и «Продолжить наблюдение»;
- при ошибке сохранения цели — сообщение «Не удалось установить цель. Попробуйте ещё раз.».

Диалог ручной цели: поле «Дневная цель, мл», проверка диапазона 1…2 147 483 647 мл, кнопки «Сохранить» и «Отмена», сообщение об ошибке. В режиме наблюдения настройки воды показывают подсказку «Сохранение дневной цели завершит наблюдение. Цель начнёт действовать сегодня.»; поле цели пустое, даже если в базе осталась устаревшая строка.

## 5. Проверки

Фактически выполнен полный чистовой прогон:

```powershell
$env:JAVA_HOME="$env:USERPROFILE/.jdks/temurin-17"
./gradlew.bat clean testDebugUnitTest assembleDebug --no-build-cache --rerun-tasks --console=plain
```

PASS, `BUILD SUCCESSFUL in 2m 22s`.

Итог: **235 тестов, 0 failures, 0 errors, 0 skipped** (28 XML-наборов). Прирост к задаче 02.11 — 43 теста:

| Набор | Тестов | Изменение | Что проверяет |
|---|---:|---:|---|
| `ObservationAverageTest` (новый) | 12 | +12 | пустое наблюдение, 2 дня, 3 дня, 7 дней, пропуск дня без записей, несколько записей дня, день выбора, текущий день, полночь, зона, округление, нулевой объём |
| `ObservationUiTest` (новый) | 8 | +8 | карточка и предложение, установка среднего, недостаточно данных, ручная цель, ошибка ввода, продолжение наблюдения, пересоздание Activity, светлая тема, ручная цель из настроек воды |
| `TodayViewModelTest` | 48 | +13 | среднее по завершённым дням, пропуски, суммирование, исключение дня старта и текущего дня, полночь, установка цели, продолжение, ручная цель и ошибки, пересоздание ViewModel |
| `AppSettingsStoreTest` | 12 | +4 | атомарное сохранение первого дня, очистка при `GOAL` и сбросе, сохранение после переоткрытия DataStore |
| `DailyWaterGoalDaoTest` | 9 | +3 | начальная цель действует сегодня, заменяет сегодняшние и будущие цели, не трогает историю, отклоняет неверные значения |
| `OnboardingViewModelTest` | 10 | +1 | «Не знаю» сохраняет первый полный день; режим предыдущей версии без дня старта перезапускается с завтрашнего дня |
| `WaterSettingsViewModelTest` | 19 | +2 | ручная цель в наблюдении действует сегодня и завершает наблюдение; сохранение только объёмов наблюдение не завершает |

Соответствие сценариям задачи:

1. Нет завершённых дней — среднего нет, показываются «Пока недостаточно данных для расчёта» и ручной ввод: `ObservationAverageTest.noCompletedDaysMeanNoAverage`, `ObservationUiTest.insufficientDataOffersManualGoalThatAppliesToday`, `TodayViewModelTest.observationAverageIsAbsentUntilThreeCompletedDaysExist`.
2. Один-два дня — наблюдение продолжается, среднее не показывается: `ObservationAverageTest.fewerThanThreeCompletedDaysKeepObservationRunning`, `TodayViewModelTest.observationAverageIsAbsentUntilThreeCompletedDaysExist`.
3. Три завершённых дня — среднее и предложение цели: `ObservationAverageTest.threeCompletedDaysAreAveraged`, `ObservationUiTest.enoughDaysShowAverageAndTheOffer`, `TodayViewModelTest.observationAverageCountsOnlyCompletedDaysWithEntries`.
4. Четыре-семь дней — среднее по всем дням с записями: `ObservationAverageTest.fourToSevenDaysAreAveraged`.
5. День выбора «Не знаю» исключён — наблюдение начинается со следующего дня: `OnboardingViewModelTest.unknownChoiceStoresObservationModeWithoutAGoal`, `ObservationAverageTest.daysBeforeObservationStartAreExcluded`.
6. Текущий незавершённый день исключён, после полуночи предыдущий день включается: `ObservationAverageTest.currentIncompleteDayIsExcluded`, `ObservationAverageTest.entryAtLocalMidnightBelongsToTheNewDay`, `TodayViewModelTest.observationAverageIgnoresTheCurrentIncompleteDayAtMidnight`, `TodayViewModelTest.observationAverageIncludesThePreviousDayAfterMidnightRollover`.
7. День без записей не считается нулём: `ObservationAverageTest.dayWithoutEntriesIsNotCountedAsZero`, `TodayViewModelTest.observationAverageSkipsDaysWithoutEntries`.
8. Несколько записей одного дня суммируются: `ObservationAverageTest.severalEntriesOnOneDayAreSummed`, `TodayViewModelTest.observationAverageSumsSeveralEntriesOfOneDay`.
9. Округление до целого миллилитра: `ObservationAverageTest.averageIsRoundedToWholeMilliliters`.
10. Установка среднего: цель действует сегодня, режим `GOAL`, прогресс появляется, история воды не изменяется: `ObservationUiTest.installedAverageBecomesTodaysGoalAndEndsObservation`, `TodayViewModelTest.installingObservedAverageSetsTodaysGoalAndEndsObservation`, `DailyWaterGoalDaoTest.initialObservationGoalAppliesTodayAndKeepsHistory`.
11. «Продолжить наблюдение»: режим сохраняется, предложение скрывается и возвращается: `ObservationUiTest.continuingObservationHidesTheOfferAndAllowsShowingItAgain`, `TodayViewModelTest.continuingObservationKeepsTheModeAndCanOfferTheGoalAgain`.
12. Ручная цель: действует сегодня, завершает наблюдение, неверные значения отклоняются, работает из карточки и из настроек воды: `ObservationUiTest.insufficientDataOffersManualGoalThatAppliesToday`, `ObservationUiTest.invalidManualGoalKeepsTheDialogAndObservation`, `ObservationUiTest.manualGoalFromWaterSettingsEndsObservationAndAppliesToday`, `TodayViewModelTest.manualGoalDuringObservationSetsTodaysGoalAndEndsObservation`, `TodayViewModelTest.invalidManualGoalIsRejectedAndObservationContinues`, `WaterSettingsViewModelTest.savingGoalDuringObservationAppliesTodayAndEndsObservation`.

Дополнительно проверены:

- ошибка записи цели не маскируется под успех, наблюдение сохраняется, повторная попытка устанавливает то же среднее — `TodayViewModelTest.failedObservedGoalInstallationKeepsObservationAndReportsTheError`;
- пересоздание ViewModel и Activity не сбрасывает наблюдение и среднее — `TodayViewModelTest.observationStateAndAverageSurviveViewModelRecreation`, `ObservationUiTest.observationStateSurvivesActivityRecreation`;
- светлая тема карточки наблюдения — `ObservationUiTest.observationCardRendersInLightTheme`;
- группировка записей по локальной зоне — `ObservationAverageTest.entriesAreGroupedByLocalTimeZone`;
- сохранение первого дня наблюдения после переоткрытия DataStore — `AppSettingsStoreTest.observationStartSurvivesDataStoreReopen`;
- транзакция начальной цели не удаляет исторические цели — `DailyWaterGoalDaoTest.initialObservationGoalAppliesTodayAndKeepsHistory`;
- сохранение только объёмов воды в наблюдении не создаёт цель — `WaterSettingsViewModelTest.savingOnlyVolumesDuringObservationKeepsObservationWithoutGoal`.

## 6. Сборка и APK

APK: `artifacts/task02.12/DayBalance-task02.12-OBSERVATION-AVERAGE.apk`

Размер: 11 081 712 байт.

SHA-256: `B6AE6D7C1A43F7F0A2B1F445ABA4C89D05EA50BCEEE33355AE48963FB38734BC`

Проверки APK:

- `aapt2 dump badging`: пакет `com.example.daybalance`, версия `0.1.0`, minSdk 26, targetSdk 36, activity `com.example.daybalance.MainActivity`.
- `aapt2 dump resources`: присутствуют `observation_title`, `observation_average`, `observation_offer`, `observation_manual_goal`, `manual_goal_title`, `water_settings_observation_hint`.
- `apksigner verify --verbose`: `Verifies`, подпись APK Signature Scheme v2, отладочный сертификат.

Журналы: `final-verification.log`, `aapt2-badging.txt`, `aapt2-resources.txt`, `apksigner-verify.txt`; XML-отчёты: `TEST-*.xml`.

## 7. Ручная проверка

Эмулятор и физическое устройство не запускались по указанию пользователя. Скриншоты не создавались. Поведение проверено Compose UI-тестами Robolectric в тёмной и светлой конфигурациях, включая пересоздание Activity, ввод ручной цели, установку среднего и ошибку ввода. Установка APK и визуальная оценка не выполнялись.

## 8. Известные ограничения

- Пользователь, выбравший наблюдение в версии 02.11, не имеет сохранённого первого дня. При обновлении наблюдение перезапускается со следующего календарного дня; восстановить уже прошедшие дни нельзя, потому что дата начала ранее не сохранялась. Записи воды при этом не изменяются.
- Отказ «Продолжить наблюдение» не сохраняется между перезапусками приложения: после пересоздания предложение цели снова видно. Это осознанное состояние сеанса.
- Среднее считается по всем завершённым дням наблюдения, а не только по первым семи: наблюдение может длиться дольше рекомендуемых 3–7 дней.
- При смене часового пояса старые записи группируются по текущей зоне приложения; отдельные исторические границы дней наблюдения не сохраняются. Сами записи воды не изменяются.
- Если нажать «Установить цель» ровно в момент смены суток, установится значение, показанное в предложении; это же значение было рассчитано для предыдущего состояния экрана. Отдельной блокировки нажатия на границе дня нет.
- В наблюдении на карточке воды остаётся существующая кнопка «Установить цель», которая открывает настройки воды; новая карточка наблюдения предлагает установить среднее или ввести цель вручную. Это два разных пути, оба завершают наблюдение.
- Проверка выполнена unit/UI-тестами Robolectric; поведение на реальном устройстве, установка APK и системные жесты не проверялись.

## 9. Вопросы

Вопросов, требующих согласования, нет. Задачу 02.13 не начинал.
