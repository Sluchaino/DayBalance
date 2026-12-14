# DayBalance

Офлайн Android-приложение для учёта воды, питания и веса. Интерфейс — на русском языке.

## Возможности

- Учёт воды и питания с настраиваемым началом дня, историей записей и статистикой.
- Настройка цели воды, наблюдение за потреблением и постепенное повышение цели.
- История веса с графиком, недельными средними и напоминаниями.

## Состояние и документация

Реализация [задачи 02.33](docs/tasks/TASK_02.33.md) ожидает проверки владельцем. Актуальный этап, ограничения и результаты проверок собраны в [сводке проекта](docs/STATUS.md).

- [Техническое задание](docs/TZ.md)
- [Структура проекта](docs/PROJECT_STRUCTURE.md)
- [План задач](docs/TASKS.md) и [отчёты](docs/tasks)
- [Решения](docs/DECISIONS.md) и [дефекты](docs/BUGS.md)

В репозитории хранятся исходники и тесты. Упомянутые в отчётах APK, снимки экрана, журналы и HTML-отчёты Gradle остаются локальными.

## Конфигурация

| Компонент | Версия |
|---|---|
| Gradle | 8.14.3 |
| Android Gradle Plugin | 8.10.1 |
| Kotlin | 2.1.21 |
| Compose Compiler | плагин Kotlin 2.1.21 |
| Compose BOM | 2025.05.01 |
| Navigation Compose | 2.9.0 |
| DataStore Preferences | 1.1.6 |
| Material 3 | 1.3.2 (из Compose BOM) |
| JDK | 17 (проверено на Temurin 17.0.21) |
| `compileSdk` | 36 |
| `targetSdk` | 36 |
| `minSdk` | 26 |
| Android Build Tools | 36.0.0 |
| `namespace` / `applicationId` | `com.example.daybalance` |
| `versionCode` / `versionName` | `1` / `0.1.0` |

`namespace` и `applicationId` временные — до согласования уникального идентификатора перед публикацией.

## Сборка

Требования: JDK 17 и Android SDK Platform 36 с Build Tools 36.0.0. Путь к SDK задаётся в `local.properties`; этот файл содержит локальный путь и не предназначен для публикации.

Windows:

```bat
gradlew.bat assembleDebug
```

macOS/Linux:

```bash
./gradlew assembleDebug
```

Готовый APK: `app/build/outputs/apk/debug/app-debug.apk`.

Установка на подключённый эмулятор или устройство:

```bat
gradlew.bat installDebug
```

Если `JAVA_HOME` не указывает на JDK 17, укажите его перед сборкой.

## Тесты

Для запуска локальных тестов, включая Robolectric, выполните `gradlew.bat :app:testDebugUnitTest` в Windows или `./gradlew :app:testDebugUnitTest` в macOS и Linux. Этот же набор проверяет [GitHub Actions](.github/workflows/regression.yml).
