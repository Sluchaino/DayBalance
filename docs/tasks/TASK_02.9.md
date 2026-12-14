# Задача 02.9 — Дневная цель воды и прогресс на «Сегодня»

Дата: 18.11.2026. Статус: реализована; `testDebugUnitTest` и `assembleDebug` — PASS. Проверено на эмуляторе `Medium_Phone_API_37.0`. APK: `artifacts/task02.9/DayBalance-task02.9-WATER-GOAL.apk`.

## 1. Что реализовано

- В экран «Настройки воды» добавлено поле «Дневная цель, мл». Цель задаётся вручную, произвольное значение по умолчанию не подставляется.
- Первая установленная цель применяется сразу. Последующие изменения цели вступают в силу со следующего календарного дня; текущий и прошлые дни не пересчитываются.
- Каждая версия цели хранится отдельной строкой с датой начала действия. Цель дня — последняя запись с датой не позже этого дня, поэтому исторические цели сохраняются.
- Повторное изменение цели в тот же день заменяет ещё не вступившую в силу запись на следующий день, а не создаёт цепочку промежуточных целей.
- Если сохранить настройки без изменения поля цели (например, поменять только объём стакана или глотка), отложенная цель не перезаписывается.
- После первой цели пустое поле запрещено: существующую цель нельзя случайно удалить. Пустое поле допускается только пока цели нет.
- В карточке «Вода» показывается:
  - выпито и цель: `0 / 1000 мл`;
  - фактический процент: `Прогресс: 75%`;
  - полоса прогресса, ограниченная 100 %;
  - остаток: `Осталось: 250 мл`;
  - при достижении цели — «Цель выполнена» вместо остатка.
- При превышении цели процент остаётся фактическим (`120%`), а полоса заполнена полностью.
- Пока цели нет, карточка показывает только выпитый объём, предложение задать цель и кнопку перехода в настройки. Кнопка «Установить цель» находится в заголовке карточки слева от шестерёнки; при установленной цели она не показывается. Процент и полоса не показываются, деления на ноль нет.
- Прогресс обновляется автоматически после добавления воды: сумма приходит из Room Flow, цель — из Flow таблицы целей, итог собирается в `StateFlow`.
- Цель отображается для текущего календарного дня. При наступлении нового дня подписка переключается на цель, действующую в этом дне.
- Схема Room обновлена до версии 3 с явной миграцией 2 → 3. Destructive migration не используется.
- Прогрессия, первоначальное наблюдение, подсказка «стаканы + глотки», статистика, графики и редактирование истории не реализовывались — по ограничениям задачи.

## 2. Файлы

Созданы:

- `app/src/main/java/com/example/daybalance/domain/water/DailyWaterGoal.kt` — модель цели и изменения, проверка ввода, расчёт `WaterGoalProgress` через `BigDecimal`.
- `app/src/main/java/com/example/daybalance/data/local/entity/DailyWaterGoalEntity.kt` — таблица `daily_water_goals` с ключом по дню начала действия.
- `app/src/main/java/com/example/daybalance/data/local/dao/DailyWaterGoalDao.kt` — выбор действующей и следующей цели, транзакционная запись первой цели/изменения на завтра.
- `app/src/main/java/com/example/daybalance/data/repository/WaterGoalRepository.kt` — чтение цели на дату, следующей цели и сохранение изменения.
- `app/src/test/java/com/example/daybalance/domain/water/DailyWaterGoalTest.kt` — 10 unit-тестов валидации и прогресса.
- `app/src/test/java/com/example/daybalance/data/local/DailyWaterGoalDaoTest.kt` — 6 тестов применения цели, истории и отложенных изменений.
- `app/src/test/java/com/example/daybalance/data/local/DailyWaterGoalPersistenceTest.kt` — проверка сохранения текущей и отложенной целей после переоткрытия БД.
- `docs/tasks/TASK_02.9.md` — этот отчёт.
- `artifacts/task02.9/` — журналы, XML-отчёты, скриншоты, APK и результаты проверки APK.

Изменены:

- `app/src/main/java/com/example/daybalance/data/local/AppDatabase.kt` — версия 3, сущность и DAO цели, миграция 2 → 3.
- `app/src/main/java/com/example/daybalance/ui/today/TodayViewModel.kt` — наблюдение цели текущего дня и расчёт прогресса в общем `StateFlow`.
- `app/src/main/java/com/example/daybalance/ui/today/TodayScreen.kt` — объём с целью, процент, полоса, остаток, «Цель выполнена», состояние без цели.
- `app/src/main/java/com/example/daybalance/ui/settings/WaterSettingsViewModel.kt` — загрузка текущей и отложенной цели, проверка поля, первая цель сразу, изменения со следующего дня, защита от перезаписи неизменённой цели.
- `app/src/main/java/com/example/daybalance/ui/settings/WaterSettingsScreen.kt` — поле цели, подсказки, ошибки, дата отложенной цели, сообщения после сохранения.
- `app/src/main/res/values/strings.xml` — тексты цели, прогресса, остатка, выполнении цели, подсказок и ошибок.
- `app/src/test/java/com/example/daybalance/data/local/AppDatabaseMigrationTest.kt` — проверка миграции 2 → 3 с сохранением данных.
- `app/src/test/java/com/example/daybalance/ui/today/TodayViewModelTest.kt` — 4 новых сценария цели и прогресса.
- `app/src/test/java/com/example/daybalance/ui/settings/WaterSettingsViewModelTest.kt` — 7 новых сценариев цели.
- `app/src/test/java/com/example/daybalance/WaterSettingsUiTest.kt` — 4 новых UI-сценария цели, включая светлую тему.
- `README.md`, `docs/PROJECT_STRUCTURE.md` — актуальное состояние проекта.

## 3. Хранение цели и расчёт прогресса

Таблица `daily_water_goals`:

```text
effective_date_epoch_day INTEGER NOT NULL PRIMARY KEY
goal_ml                    INTEGER NOT NULL
```

Правило выбора цели:

```text
goalFor(day) = последняя запись,
               у которой effective_date_epoch_day <= day
```

Запись новой цели в транзакции:

- если действующей цели нет — новая строка создаётся на сегодня и применяется сразу;
- если действующая цель есть и значение отличается — строка создаётся на завтра (`today + 1`) и применяется со следующего дня;
- если значение совпадает с действующим — запись не создаётся;
- повторное изменение в тот же день заменяет завтрашнюю строку, потому что ключ таблицы — дата начала действия;
- прошлые строки не изменяются и не удаляются.

Расчёт:

```text
percentage        = floor(consumedMl × 100 / goalMl)
remainingMl       = max(0, goalMl − consumedMl)
indicatorProgress = clamp(consumedMl / goalMl, 0..1)
isGoalReached     = consumedMl >= goalMl
```

Процент считается через `BigDecimal` с округлением вниз, поэтому большое потребление не переполняет `Long`; результат дополнительно ограничен `Long.MAX_VALUE`. При отсутствии цели или `goalMl <= 0` прогресс не создаётся, и UI не показывает процент. Отрицательное потребление приводится к нулю.

Примеры: `500 / 1000 = 50%`, `1000 / 1000 = 100%`, `1200 / 1000 = 120%` при полосе 100 %, `0 / 1000 = 0%`.

Допустимый диапазон цели — от 1 до `MAX_WATER_ENTRY_ML` (`2 147 483 647` мл), то есть тот же предел, что и у записи воды. Ноль, отрицательные, дробные и слишком большие значения отклоняются с сообщением.

## 4. Тесты

Фактически выполнен полный чистовой прогон:

```powershell
$env:JAVA_HOME="$env:USERPROFILE/.jdks/temurin-17"
./gradlew.bat clean testDebugUnitTest --no-build-cache --rerun-tasks --console=plain
```

PASS. Всего **148 тестов, 0 failures, 0 errors, 0 skipped** (20 XML-файлов). После переноса кнопки «Установить цель» финальный прогон `testDebugUnitTest assembleDebug --rerun-tasks --console=plain` также PASS, `BUILD SUCCESSFUL in 1m 18s`.

Новые наборы и сценарии:

| Набор | Тестов | Что проверяет |
|---|---:|---|
| `DailyWaterGoalTest` (новый) | 10 | 50/100/120 %, 0 %, отсутствие цели, неположительная цель, переполнение процента, валидация |
| `DailyWaterGoalDaoTest` (новый) | 6 | первая цель сразу, изменение со следующего дня, исторические цели, повторная замена отложенной цели, неизменная цель, невалидные значения |
| `DailyWaterGoalPersistenceTest` (новый) | 1 | текущая и отложенная цели после переоткрытия БД |
| `AppDatabaseMigrationTest` (+1) | 2 | миграция 2 → 3 сохраняет воду и создаёт таблицу целей |
| `TodayViewModelTest` (+4) | 30 | цель без пересоздания экрана, прогресс после добавления воды, отсутствие процента без цели, цель следующего дня |
| `WaterSettingsViewModelTest` (+7) | 17 | первая цель сразу, изменение со следующего дня, сохранение объёмов не перезаписывает отложенную цель, отложенная цель при повторном открытии, ошибки и запрет очистки |
| `WaterSettingsUiTest` (+4) | 9 | карточка без цели, положение кнопки цели левее шестерёнки, прогресс и превышение цели, отложенная цель, светлая тема |

Соответствие обязательным проверкам:

- `500 / 1000 = 50%` — `DailyWaterGoalTest.fiveHundredOfOneThousandIsFiftyPercent`.
- `1000 / 1000 = 100%` — `DailyWaterGoalTest.exactlyReachedGoalIsOneHundredPercent`, `TodayViewModelTest.progressUpdatesImmediatelyAfterAddingWater`.
- `1200 / 1000 = 120%`, полоса 100 % — `DailyWaterGoalTest.exceedingGoalKeepsActualPercentageButCapsTheIndicator`, `WaterSettingsUiTest.goalProgressUpdatesAfterAddingWaterAndWhenExceedingTheGoal`.
- `0 / 1000 = 0%` — `DailyWaterGoalTest.zeroConsumedIsZeroPercent`.
- Цели нет — `DailyWaterGoalTest.noGoalProducesNoProgress`, `TodayViewModelTest.withoutGoalWaterIsTrackedButNoPercentageIsShown`, `WaterSettingsUiTest.withoutGoalWaterCardAsksToSetOneAndShowsNoPercentage`.
- Невалидная цель — `DailyWaterGoalTest.invalidGoalValuesAreRejected`, `DailyWaterGoalDaoTest.invalidGoalValuesAreRejectedWithoutWriting`, `WaterSettingsViewModelTest.invalidGoalValuesShowErrorsAndAreNotSaved`, `WaterSettingsUiTest.invalidValuesShowFieldErrorsAndAreNotSaved`.
- Изменение со следующего дня — `WaterSettingsViewModelTest.changingAnExistingGoalAppliesFromTomorrowAndKeepsToday`, `TodayViewModelTest.nextDayUsesTheGoalScheduledForThatDay`, `WaterSettingsUiTest.changingTheGoalKeepsTodayAndSchedulesTheNextDay`.
- Исторические цели не переписываются — `DailyWaterGoalDaoTest.historicalGoalsAreNotRewritten`.
- Перезапуск — `DailyWaterGoalPersistenceTest.currentAndPendingGoalsSurviveDatabaseReopen`, `AppDatabaseMigrationTest.migration2To3KeepsWaterAndCreatesGoalTable`.
- Прогресс после добавления воды — `TodayViewModelTest.progressUpdatesImmediatelyAfterAddingWater`, `WaterSettingsUiTest.goalProgressUpdatesAfterAddingWaterAndWhenExceedingTheGoal`.
- Светлая и тёмная темы — `WaterSettingsUiTest.goalProgressRendersInLightTheme`, `waterSettingsScreenRendersInLightTheme`; остальные тесты класса идут в конфигурации `night`.
- Кнопка «Установить цель» находится левее шестерёнки — `WaterSettingsUiTest.withoutGoalWaterCardAsksToSetOneAndShowsNoPercentage` сравнивает границы кнопок через `getUnclippedBoundsInRoot`.

Журнал: `artifacts/task02.9/testDebugUnitTest.log`; XML-отчёты: `artifacts/task02.9/TEST-*.xml`.

## 5. Сборка и APK

Фактически выполнено после переноса кнопки:

```powershell
./gradlew.bat testDebugUnitTest assembleDebug --rerun-tasks --console=plain
```

PASS, `BUILD SUCCESSFUL in 1m 18s`. Ошибок компиляции нет. Единственное сообщение — штатное предупреждение debug-сборки о невозможности strip `libandroidx.graphics.path.so` и `libdatastore_shared_counter.so`; библиотеки упакованы как есть.

APK: `artifacts/task02.9/DayBalance-task02.9-WATER-GOAL.apk`

Размер: 11 002 388 байт.

SHA-256: `A8437FBC24A159B97FA933CFE2310ED0517FA0DB780F5851204E6BC7E7D6F6B7`

Проверки APK:

- `aapt2 dump badging`: пакет `com.example.daybalance`, версия `0.1.0`, minSdk 26, targetSdk 36, activity `com.example.daybalance.MainActivity`.
- `aapt2 dump resources`: в APK присутствуют строки `water_goal_not_set`, `water_goal_reached`, `water_goal_set_button`, `water_settings_goal_label`, `water_settings_goal_pending`, `water_settings_saved_goal_now`, `water_settings_saved_goal_scheduled`, `water_progress_percent`, `water_progress_remaining`, `water_progress_volume`.
- `apksigner verify --verbose`: `Verifies`, подпись APK Signature Scheme v2, отладочный сертификат.

Журналы: `artifacts/task02.9/final-verification.log`, `assembleDebug.log`, `aapt2-badging.txt`, `aapt2-resources.txt`, `apksigner-verify.txt`.

## 6. Ручная проверка на эмуляторе

Эмулятор: `Medium_Phone_API_37.0` (Android API 37). APK установлен через `adb install`, приложение запускалось после `force-stop`. После переноса кнопки эмулятор не запускался по указанию пользователя; положение кнопки проверено UI-тестом.

Проверено:

1. Чистое состояние после очистки данных приложения: карточка показывает `0 мл`, предложение задать цель и кнопку; процента и полосы нет — `screen-today-no-goal.png`.
2. Экран «Настройки воды»: поле «Дневная цель, мл» пустое, подсказка для первой цели — `screen-settings.png`.
3. Установка цели 1000 мл: цель применилась сразу, карточка показывает `0 / 1000 мл`, `Прогресс: 0%`, `Осталось: 1000 мл` — `screen-goal-set.png`.
4. Добавление 750 мл: `750 / 1000 мл`, `Прогресс: 75%`, `Осталось: 250 мл`, полоса заполнена на три четверти — `screen-750.png`.
5. Добавление ещё 250 мл: `1000 / 1000 мл`, `Прогресс: 100%`, «Цель выполнена», остаток скрыт — `screen-1000.png`.
6. Добавление ещё 200 мл: `1200 / 1000 мл`, `Прогресс: 120%`, полоса заполнена полностью, «Цель выполнена» — `screen-1200.png`.
7. Тёмная тема: те же значения и читаемые цвета — `screen-dark.png`.
8. Перезапуск процесса: после `force-stop` и повторного запуска сохранились `1200 / 1000 мл` и `120%` — `screen-restart.png`.
9. Изменение цели на 1200 мл: сегодняшняя карточка осталась `1200 / 1000 мл`, появилось сообщение «Настройки сохранены. Новая цель начнёт действовать с 18.11.2026.» — `screen-water-settings-pending.png`. Часы эмулятора показывали 17.11.2026, поэтому дата следующего дня корректна.

Скриншоты и XML-дампы экранов находятся в `artifacts/task02.9/`. Скриншот `screen-today-no-goal.png` сделан до переноса кнопки «Установить цель» в заголовок; актуальное положение подтверждено UI-тестом.

Ограничения ручной проверки:

- Проверялась только отладочная сборка на одном эмуляторе; физическое устройство не использовалось.
- Смена цели проверена на следующем дне по часам эмулятора только через дату в сообщении; реальный переход через полночь с новой целью проверен unit-тестами `TodayViewModelTest.nextDayUsesTheGoalScheduledForThatDay` и `WaterSettingsViewModelTest.changingAnExistingGoalAppliesFromTomorrowAndKeepsToday`.
- Миграция существующей пользовательской базы проверена тестом Room, а не установкой поверх старой версии на эмуляторе.

## 7. Вопросы

Вопросов, требующих согласования, нет. Следующую задачу не начинал.
