# Задача 02.10 — Подсказка «стаканы и глотки» на остаток дневной цели

Дата: 18.11.2026. Статус: реализована; `testDebugUnitTest` и `assembleDebug` — PASS. Эмулятор не запускался по указанию пользователя. APK подготовлен для проверки: `artifacts/task02.10/DayBalance-task02.10-WATER-GOAL-HINT.apk`.

## 1. Что реализовано

- В карточке «Вода» под строкой дневной цели `выпито / цель мл` добавлена подсказка `≈ N стаканов и M глотков` об оставшемся объёме.
- Оставшийся объём раскладывается на целое число полных стаканов; глотки считаются только для остатка после стаканов и округляются вверх.
- Нулевая часть не показывается: при нуле стаканов выводятся только глотки, при нуле глотков — только стаканы.
- При отсутствии дневной цели, достижении или превышении цели подсказка не показывается. Вместо неё после достижения цели остаётся статус «Цель выполнена».
- Надпись «Выпито сегодня» и строка «Осталось: X мл» удалены из карточки; подсказка осталась на прежнем месте — сразу под `выпито / цель мл`.
- Формы слов выбираются по русским правилам для чисел 1, 2, 5, 11, 21, 22 и т. д. Выбор формы не зависит от системной локали устройства, поэтому русский интерфейс не получит английские правила множественного числа.
- Подсказка пересчитывается автоматически после добавления воды, при изменении дневной цели, объёма стакана, объёма глотка и при переходе на новый день с другой действующей целью.
- Расчёт вынесен из Composable в отдельные тестируемые функции. В Room/DataStore количество стаканов и глотков не сохраняется.
- Логика добавления воды, исторические записи, прогрессия, навигация и схема базы данных не изменялись.

## 2. Файлы

Созданы:

- `app/src/main/java/com/example/daybalance/domain/water/WaterGoalHint.kt` — модель подсказки и безопасный расчёт полных стаканов и глотков для оставшегося объёма.
- `app/src/main/java/com/example/daybalance/ui/today/WaterGoalHintText.kt` — выбор русской формы слова и сборка строки подсказки.
- `app/src/test/java/com/example/daybalance/domain/water/WaterGoalHintTest.kt` — 8 unit-тестов расчёта остатка, границ и переполнения.
- `app/src/test/java/com/example/daybalance/ui/today/WaterGoalHintTextTest.kt` — 5 тестов форм слов и сборки строки.
- `app/src/test/java/com/example/daybalance/WaterGoalHintUiTest.kt` — 8 UI-тестов остатка, карточки воды, настроек, тем и малого экрана.
- `docs/tasks/TASK_02.10.md` — этот отчёт.
- `artifacts/task02.10/` — журнал сборки и тестов, XML-отчёты, APK и результаты проверки APK.

Изменены:

- `app/src/main/java/com/example/daybalance/ui/today/TodayViewModel.kt` — расчёт подсказки в общем `StateFlow` из остатка действующей цели и текущих настроек.
- `app/src/main/java/com/example/daybalance/ui/today/TodayScreen.kt` — подсказка под `выпито / цель мл`; удалены «Выпито сегодня» и «Осталось: X мл».
- `app/src/main/res/values/strings.xml` — тексты подсказки и формы слов; удалены `water_today_label` и `water_progress_remaining`.
- `app/src/test/java/com/example/daybalance/ui/today/TodayViewModelTest.kt` — 4 сценария: появление подсказки, изменение настроек, остаток после питья, новый день с другой целью.
- `app/src/test/java/com/example/daybalance/WaterSettingsUiTest.kt` — проверки подсказки по остатку и отсутствия строки «Осталось».
- `README.md`, `docs/PROJECT_STRUCTURE.md` — актуальное состояние проекта.

## 3. Расчёт

```text
glasses   = remainingMl / glassVolumeMl
remainder = remainingMl % glassVolumeMl
sips      = 0, если remainder = 0
            remainder / sipVolumeMl + (1, если remainder % sipVolumeMl != 0)
```

Особенности реализации:

- Используется целочисленная арифметика `Long`.
- Деление выполняется до сложения, поэтому округление вверх не переполняет `Long`.
- Остаток всегда меньше объёма стакана, поэтому количество глотков невелико и не переполняется.
- При `remainingMl == null`, `remainingMl <= 0`, `glassVolumeMl <= 0` или `sipVolumeMl <= 0` возвращается `null`: деления на ноль, нулевой и отрицательной подсказки нет.
- Формула не переводит весь остаток в глотки: глотки относятся только к остатку после полных стаканов.

Примеры:

| Остаток | Стакан | Глоток | Результат |
|---|---:|---:|---|
| 1000 мл | 350 мл | 20 мл | 2 стакана и 15 глотков |
| 700 мл | 350 мл | 20 мл | 2 стакана |
| 100 мл | 350 мл | 20 мл | 5 глотков |
| 360 мл | 350 мл | 20 мл | 1 стакан и 1 глоток |
| 1000 мл | 400 мл | 25 мл | 2 стакана и 8 глотков |
| 351 мл | 350 мл | 20 мл | 1 стакан и 1 глоток |
| 250 мл | 350 мл | 20 мл | 13 глотков |
| 500 мл | 350 мл | 20 мл | 1 стакан и 8 глотков |

## 4. Интерфейс

Строка находится непосредственно под `выпито / цель мл`, перед полосой прогресса, и показывает, сколько осталось выпить. Она отображается, пока установлена цель и остаток больше нуля. После достижения или превышения цели подсказка скрывается, а статус «Цель выполнена» остаётся. Отдельной строки «Осталось: X мл» и надписи «Выпито сегодня» в карточке больше нет.

Формы слов:

- `1 стакан`, `2 стакана`, `5 стаканов`, `11 стаканов`, `21 стакан`, `22 стакана`;
- `1 глоток`, `2 глотка`, `5 глотков`, `11 глотков`, `21 глоток`, `22 глотка`;
- при обеих частях: `≈ 2 стакана и 15 глотков`;
- только одна часть: `≈ 2 стакана` или `≈ 5 глотков`.

Строка использует `bodyMedium`, цвет `onSurfaceVariant` и переносится по ширине карточки. На экране шириной 320dp она помещается и остаётся видимой.

## 5. Тесты

Выполнен полный чистовой прогон:

```powershell
$env:JAVA_HOME="$env:USERPROFILE/.jdks/temurin-17"
./gradlew.bat clean testDebugUnitTest assembleDebug --no-build-cache --rerun-tasks --console=plain
```

PASS, `BUILD SUCCESSFUL in 1m 59s`, 46 задач выполнено.

Итог: **173 теста, 0 failures, 0 errors, 0 skipped** (23 XML-набора). Сценариев по задаче — 25:

| Набор | Тестов | Что проверяет |
|---|---:|---|
| `WaterGoalHintTest` (новый) | 8 | расчёт остатка, примеры, нулевой остаток, невалидные объёмы, минимумы, большие значения, округление вверх |
| `WaterGoalHintTextTest` (новый) | 5 | формы 1/2/5/11/21/22, обе части, нулевые части, независимость от локали |
| `WaterGoalHintUiTest` (новый) | 8 | отсутствие цели, 1000/350/20, остаток после 750 мл, достижение цели, изменение настроек, только стаканы, только глотки, малый экран, светлая тема |
| `TodayViewModelTest` (+4) | 34 | появление подсказки, пересчёт при смене настроек, остаток после питья, новый день с другой целью |

Соответствие обязательным проверкам:

- `1000/350/20` — `WaterGoalHintTest.fullGoalExamplesAreSplitIntoGlassesAndSips`, `WaterGoalHintUiTest.goalAndDefaultVolumesShowCombinedHint`.
- `700/350/20` — `WaterGoalHintTest.fullGoalExamples...`, `WaterGoalHintUiTest.hintOmitsZeroSips`.
- `100/350/20` — `WaterGoalHintTest.fullGoalExamples...`, `WaterGoalHintUiTest.hintOmitsZeroGlasses`.
- `360/350/20` — `WaterGoalHintTest.fullGoalExamples...`.
- `1000/400/25` — `WaterGoalHintTest.fullGoalExamples...`, `WaterGoalHintUiTest.hintUpdatesAfterSavingNewUnitVolumes`.
- `351/350/20` — `WaterGoalHintTest.fullGoalExamples...`.
- Остаток 250/350/20 → 13 глотков — `WaterGoalHintTest.onlyTheRemainingVolumeIsSplit`, `TodayViewModelTest.goalHintDescribesOnlyTheRemainingVolume`, `WaterGoalHintUiTest.hintDescribesTheRemainingVolumeUntilTheGoalIsReached`.
- Остаток 500/350/20 → 1 стакан и 8 глотков — `WaterGoalHintTest.additionalExamplesAreCalculatedCorrectly`, `WaterSettingsUiTest.goalProgressRendersInLightTheme`.
- Отсутствие цели или нулевой остаток — `WaterGoalHintTest.noRemainingVolumeProducesNoHint`, `TodayViewModelTest.goalHintIsAbsentWithoutGoalAndAppearsWhenGoalIsSet`, `...goalHintDescribesOnlyTheRemainingVolume`, `WaterGoalHintUiTest.hintIsHiddenWithoutAGoal`, `...hintDescribesTheRemainingVolumeUntilTheGoalIsReached`.
- Минимальные объёмы — `WaterGoalHintTest.minimumAllowedVolumesProduceOnlyTheNonZeroPart`.
- Большие значения — `WaterGoalHintTest.largeRemainingVolumeDoesNotOverflow`.
- Склонения 1, 2, 5, 11, 21, 22 — `WaterGoalHintTextTest.glassesUseRussianFormsForRequiredNumbers`, `...sipsUseRussianFormsForRequiredNumbers`, `...russianPluralFormFollowsRussianRulesWithoutDependingOnLocale`.
- Обновление при изменении настроек — `TodayViewModelTest.goalHintUpdatesImmediatelyWhenUnitVolumesChange`, `WaterGoalHintUiTest.hintUpdatesAfterSavingNewUnitVolumes`.
- Переход на новый день с другой целью — `TodayViewModelTest.nextDayRecalculatesGoalHintForTheNewGoal`.
- Удалённые надписи — `WaterSettingsUiTest.goalProgressUpdatesAfterAddingWaterAndWhenExceedingTheGoal`, `WaterGoalHintUiTest.goalAndDefaultVolumesShowCombinedHint` проверяют отсутствие «Выпито сегодня» и «Осталось».
- Светлая и тёмная темы — `WaterGoalHintUiTest` по умолчанию в `night`, `hintRendersInLightTheme` в `notnight`.
- Малый экран — `WaterGoalHintUiTest.hintIsVisibleOnASmallScreen` (`w320dp-h640dp`).
- Отсутствие изменений истории воды — полный набор ранее существовавших тестов истории, настроек и сохранения воды прошёл без падений; код записи воды не изменялся.

Журнал: `artifacts/task02.10/final-verification.log`; XML-отчёты: `artifacts/task02.10/TEST-*.xml`.

## 6. Сборка и APK

Команда сборки та же, что и выше; `assembleDebug` завершился успешно. Ошибок компиляции нет. Единственное сообщение — штатное предупреждение debug-сборки о невозможности strip `libandroidx.graphics.path.so` и `libdatastore_shared_counter.so`; библиотеки упакованы как есть.

Первый запуск `clean` завершился ошибкой удаления `app/build` из-за занятого файла Gradle-демоном. После `gradlew --stop` и удаления каталога сборки команда была повторена и прошла успешно; на код и APK это не повлияло.

APK: `artifacts/task02.10/DayBalance-task02.10-WATER-GOAL-HINT.apk`

Размер: 11 004 892 байта.

SHA-256: `6354D990D6C40F12F0AD26ED0E4667F362B614CF4338E066515CF97C884CCA8E`

Проверки APK:

- `aapt2 dump badging`: пакет `com.example.daybalance`, версия `0.1.0`, minSdk 26, targetSdk 36, activity `com.example.daybalance.MainActivity`.
- `aapt2 dump resources`: присутствуют ресурсы `water_goal_hint_glasses_one/few/many`, `water_goal_hint_sips_one/few/many`, `water_goal_hint_single`, `water_goal_hint_both` с русскими текстами; ресурсы `water_today_label` и `water_progress_remaining` отсутствуют.
- `apksigner verify --verbose`: `Verifies`, подпись APK Signature Scheme v2, отладочный сертификат.

Журналы: `artifacts/task02.10/aapt2-badging.txt`, `aapt2-resources.txt`, `apksigner-verify.txt`.

## 7. Проверка интерфейса и ограничения

- Эмулятор и физическое устройство не запускались по указанию пользователя. APK передан для установки и ручной проверки.
- Интерфейс проверен Compose UI-тестами в Robolectric: тёмная тема (`w360dp-h800dp-night-xxhdpi`), светлая тема (`w360dp-h800dp-notnight-xxhdpi`) и малый экран (`w320dp-h640dp-night-xxhdpi`).
- Визуальная оценка отступов, цветов и размера шрифта на реальном экране не проводилась; скриншоты не создавались.
- Удаление «Выпито сегодня» и «Осталось: X мл», а также скрытие подсказки при нулевом остатке проверены Compose UI-тестами; вручную на устройстве интерфейс не оценивался.
- Сразу после добавления воды подсказка уменьшается на выпитый объём; при достижении и превышении цели она исчезает, статус «Цель выполнена» остаётся.
- Проверка смены цели «на следующий день» выполнена unit-тестом с подменяемым источником дня; реальный переход через полночь на устройстве не проверялся.
- Миграция базы не требовалась: схема Room и сохранённые записи не изменялись.

## 8. Вопросы

Вопросов, требующих согласования, нет. Следующую задачу не начинал.
