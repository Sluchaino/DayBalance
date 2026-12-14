# Задача 02.4 — Учёт питания

Дата: 17.11.2026. Статус: реализована; unit/интеграционные тесты и сборка PASS. Проверка на устройстве/эмуляторе не проводилась.

## 1. Что реализовано

- На экран «Сегодня» добавлена карточка Material 3 «Питание» после карточек «Вода» и «Вес».
- В карточке две кнопки: «Поел» (событие MAIN) и «Перекус» (событие SNACK). Дополнительные формы не открываются.
- При нажатии фиксируется текущее локальное время; `occurredAt` и `createdAt` берутся из одного значения часов.
- Список показывает только события текущего локального дня в формате `09:15 — Поел`, отсортированные по времени от раннего к позднему.
- Если событий нет, выводится «Сегодня событий пока нет».
- После добавления список обновляется автоматически через Flow → StateFlow.
- Повторные и быстрые нажатия не блокируются и не отбрасываются: каждое создаёт отдельное событие. Ограничения на количество событий и повторы одного типа нет.
- Карточки воды и веса, навигация, настройки и тема не изменялись.
- Редактирование, удаление, статистика, расписание, напоминания и калории не реализовывались.

## 2. Файлы

Созданы:

- `app/src/main/java/com/example/daybalance/domain/model/FoodEvent.kt` — доменная модель `FoodEvent` и enum `FoodEventType`.
- `app/src/main/java/com/example/daybalance/domain/time/DayRange.kt` — границы локальных суток и flow, обновляющийся в полночь.
- `app/src/main/java/com/example/daybalance/data/local/entity/FoodEventEntity.kt` — Room-сущность.
- `app/src/main/java/com/example/daybalance/data/local/FoodEventTypeConverter.kt` — TypeConverter enum ↔ строка.
- `app/src/main/java/com/example/daybalance/data/local/dao/FoodEventDao.kt` — SQL-запросы и вставка.
- `app/src/main/java/com/example/daybalance/data/local/AppDatabase.kt` — база Room `daybalance.db`.
- `app/src/main/java/com/example/daybalance/data/repository/FoodRepository.kt` — доступ к данным и маппинг в доменную модель.
- `app/src/main/java/com/example/daybalance/ui/today/TodayViewModel.kt` — состояние `StateFlow<TodayUiState>` и действия добавления.
- `app/src/test/java/com/example/daybalance/domain/time/DayRangeTest.kt` — тесты границ дня.
- `app/src/test/java/com/example/daybalance/data/local/FoodEventDaoTest.kt` — тесты DAO.
- `app/src/test/java/com/example/daybalance/data/local/FoodEventPersistenceTest.kt` — тест сохранения после закрытия и повторного открытия файловой базы.
- `app/src/test/java/com/example/daybalance/ui/today/TodayViewModelTest.kt` — тесты ViewModel/StateFlow.

Изменены:

- `build.gradle.kts` — плагин KSP.
- `app/build.gradle.kts` — KSP, Room, Lifecycle, тестовые зависимости, `unitTests.isIncludeAndroidResources`.
- `app/src/main/java/com/example/daybalance/ui/today/TodayScreen.kt` — карточка «Питание», кнопки, список, подключение ViewModel.
- `app/src/main/res/values/strings.xml` — строки карточки и типов событий.

Добавлен отчёт: `docs/tasks/TASK_02.4.md`.

## 3. Хранение событий

Таблица `food_events`:

| Колонка | Тип SQLite | Назначение |
|---|---|---|
| `id` | INTEGER PRIMARY KEY AUTOINCREMENT | Идентификатор |
| `event_type` | TEXT NOT NULL | `MAIN` или `SNACK` (имя enum через TypeConverter) |
| `occurred_at` | INTEGER NOT NULL | Время события, Unix ms |
| `created_at` | INTEGER NOT NULL | Время создания записи, Unix ms |

Создан индекс по `occurred_at`. Выборка дня:

```sql
SELECT * FROM food_events
WHERE occurred_at >= :startInclusive AND occurred_at < :endExclusive
ORDER BY occurred_at ASC, id ASC
```

Интервал полуоткрытый `[00:00; 24:00)`, поэтому событие ровно в 00:00 относится к новому дню, а 23:59:59.999 — к предыдущему. Границы вычисляются через `LocalDate.atStartOfDay(ZoneId.systemDefault())`, поэтому учитываются правила часового пояса и переходы на летнее/зимнее время. Старые записи не удаляются и не перезаписываются — предыдущие дни остаются в базе и доступны для истории.

`FoodRepository` отдаёт `Flow<List<FoodEvent>>`; ViewModel переключает поток запроса при смене дня и преобразует его в `StateFlow`. Room использует файловую базу `daybalance.db`, поэтому данные сохраняются после закрытия и повторного запуска приложения.

## 4. Тесты

`DayRangeTest` — 4 теста:

- начало суток по локальной полуночи;
- 00:00 относится к новому дню, предыдущая миллисекунда — к старому;
- смена дня в полночь;
- границы суток при переходе на летнее/зимнее время (23 и 25 часов).

`FoodEventDaoTest` — 7 тестов:

- сохранение MAIN и SNACK;
- сортировка по времени;
- отсечение событий вне текущего дня;
- событие ровно в 00:00 — в новом дне;
- несколько событий одного типа;
- пустой список;
- Flow отдаёт новое значение после вставки.

`FoodEventPersistenceTest` — 2 теста:

- MAIN и SNACK вместе с `occurredAt`/`createdAt` сохраняются после `close()` и повторного открытия файловой Room-базы;
- событие предыдущего дня остаётся в базе, но выборка текущего дня его не возвращает.

`TodayViewModelTest` — 7 тестов:

- пустой текущий день;
- «Поел» создаёт MAIN с текущим временем;
- «Перекус» создаёт SNACK с текущим временем;
- несколько быстрых нажатий подряд создают все события с уникальными id;
- StateFlow обновляется после каждой вставки и сохраняет хронологический порядок;
- при смене дня старые события скрываются, но остаются в хранилище;
- в новом дне показываются только новые события.

Всего: **20 тестов, 0 failures, 0 errors, 0 skipped**.

Фактически выполнено:

```powershell
$env:JAVA_HOME="$env:USERPROFILE/.jdks/temurin-17"
./gradlew.bat testDebugUnitTest --console=plain
```

PASS, `BUILD SUCCESSFUL in 17s`. Журнал: `artifacts/task02.4/testDebugUnitTest.log`, XML-отчёты: `artifacts/task02.4/TEST-*.xml`.

Автоматизированного Compose UI-теста нажатия кнопок нет; обновление интерфейса проверено на уровне DAO Flow и ViewModel StateFlow.

## 5. Сборка

Фактически выполнено после `clean`:

```powershell
$env:JAVA_HOME="$env:USERPROFILE/.jdks/temurin-17"
./gradlew.bat clean assembleDebug --console=plain
```

PASS, `BUILD SUCCESSFUL in 10s`, 37 задач. Ошибок компиляции нет. Единственное сообщение — штатное предупреждение debug-сборки о невозможности strip `libandroidx.graphics.path.so`. Журнал: `artifacts/task02.4/assembleDebug.log`.

Проверка APK через `aapt2`: ресурсы `food_card_title`, `food_button_main`, `food_button_snack`, `food_empty_today`, `food_type_main`, `food_type_snack` присутствуют.

APK: `artifacts/task02.4/DayBalance-task02.4-FOOD-TRACKING.apk`

Размер: 10 096 953 байт.

SHA-256: `CD453ECA93B290ADEC2783A0FC2926425DF6BF61F57EA459A815DD7468FF9CB0`

## 6. Ручная проверка и оставшиеся проблемы

- Эмулятор не запускался, физическое устройство не использовалось. Запуск приложения, реальные нажатия, отображение в тёмной теме и работу после перезапуска вручную не проверял.
- Смена часового пояса устройства во время открытого экрана не пересчитывает границы дня мгновенно: ViewModel берёт часы/зону при создании, новый день дополнительно подхватывается в полночь. После перезапуска приложения или пересоздания ViewModel зона применяется заново. В рамках задачи отдельная обработка системного broadcast о смене зоны не добавлялась.
- Список событий выводится обычной `Column` внутри прокручиваемого экрана. Это осознанно: вложенный `LazyColumn` в `verticalScroll` работал бы некорректно; при большом числе событий за день все строки создаются сразу.
- Визуальная проверка малого экрана и светлой темы не выполнялась по требованию не запускать симулятор.
