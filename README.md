# Копилочка

Нативное Android-приложение (Kotlin + Jetpack Compose + Room + Hilt) для автоматического учёта доходов и расходов по уведомлениям вьетнамского банка и криптобирж с конвертацией на лету в `VND`, `USD` и `RUB` через **USDT**.

## Возможности

- **Автоперехват уведомлений (`NotificationListenerService`)** по строгому белому списку приложений (почта и остальные пуши игнорируются):
  - **VietinBank iPay** (поддержка многострочного `EXTRA_BIG_TEXT`, автообновление остатка `SDC`, извлечение `TK` и `ND`, точной даты).
  - **Binance** (VietQR, депозиты, выводы, оплата).
  - **Bybit** (QR/Pay/Card, депозиты, выводы + фильтр шума `[P2P] unread message(s)`).
  - **LBank** (депозиты, выводы/оплаты).
  - Выбор любых других установленных приложений на устройстве + редактор regex-правил и **симулятор пушей**.
- **Конвертация через USDT:**
  - `USDT → VND` (Bybit P2P) и `USDT → RUB` (HTX P2P) с fallback на рыночные API (CoinGecko / `open.er-api.com`), настраиваемым спредом `%` и ручным курсом.
  - Спот-тикеры крипты (`BTC`, `ETH`, `SOL`, `TON`, `BNB`, `USDC`, `TRX`, `XRP`) через публичный API Binance / Bybit.
  - Снимок курсов сохраняется в каждую операцию — можно переключать отображение «на дату операции» / «по текущему курсу».
- **Склейка P2P-переводов:** автоматическое обнаружение встречных операций между биржей и VietinBank в окне ±20 мин и ±5% в USDT с предложением объединить пару в `TRANSFER`.
- **Инфографика и современный UI:**
  - Плоский дизайн с тёмной (`#0E1116`), светлой (`#FFFFFF`) и системной темами, **6 акцентными цветами** (Изумруд, Индиго, Небесный, Янтарь, Коралл, Монохром) + опция **Material You**.
  - 5-слотовая нижняя панель с центральной кнопкой **`+`** и калькуляторным вводом с живым пересчётом в 2 валюты.
  - Настоящие выпадающие меню (`DropdownMenu`) для выбора счёта, типа, группировки, режима курса, валюты и метрики.
  - Интерактивные графики на Compose `Canvas`: **Кольцевая диаграмма (Donut)** и **Стековые столбцы (Дни / Недели)** с подсветкой и drill-down шторкой по категориям.
- **Категории и автоправила:** полный CRUD, выбор иконки и цвета, безопасное удаление с переносом операций в «Без категории», автокатегоризация по ключевым словам/regex.
- **Резервное копирование и экспорт (SAF):** полный `.json`-бэкап (режимы *«Объединить»* LWW по UUID + `updatedAt` и *«Заменить всё»*) и экспорт `.csv` (UTF-8 BOM).

## Архитектура

- **Язык и UI:** Kotlin 2.0.21, Jetpack Compose, Material 3, Navigation Compose
- **DI и БД:** Hilt 2.52, Room 2.6.1 (схема с UUIDv7, `updatedAt`, `deletedAt` soft-delete и `BigDecimal`)
- **Сеть и фон:** OkHttp 4.12, `kotlinx.serialization`, DataStore Preferences, WorkManager 2.9
- **Требования:** `minSdk = 26` (Android 8.0+), `targetSdk = 35`, JDK 17+

## Сборка и подпись

1. Прогон unit-тестов:
   ```bash
   ./gradlew testDebugUnitTest
   ```
2. Сборка debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
3. Сборка подписанного release APK: создайте файл `keystore.properties` в корне проекта (в git не попадает):
   ```properties
   storeFile=keystore/kopilochka-release.jks
   storePassword=YOUR_PASSWORD
   keyAlias=kopilochka
   keyPassword=YOUR_PASSWORD
   ```
   И выполните:
   ```bash
   ./gradlew assembleRelease
   ```
   Готовый файл появится в `app/build/outputs/apk/release/app-release.apk`.

## Автосборка релизов через GitHub Actions

В репозитории настроен workflow [`.github/workflows/release.yml`](.github/workflows/release.yml), который запускается:
- автоматически при пуше любого тега вида `v*` (например, `v1.0.1`);
- вручную из вкладки **Actions → Build & Release APK → Run workflow**.

Для подписанной release-сборки добавьте в **Settings → Secrets and variables → Actions** четыре секрета:
- `KEYSTORE_BASE64` — содержимое `keystore/kopilochka-release.jks` в base64 (`base64 -w0 kopilochka-release.jks`);
- `KEYSTORE_PASSWORD` — пароль keystore;
- `KEY_ALIAS` — alias ключа (`kopilochka`);
- `KEY_PASSWORD` — пароль ключа.

Если секреты не заданы (например, в форке), workflow соберёт `debug` APK и всё равно приложит его к релизу.

## После установки

1. Выдайте доступ в **Ещё → Доступ к уведомлениям**.
2. Отключите ограничения энергосбережения в **Ещё → Оптимизация батареи**.
3. При необходимости проверьте `packageName` региональных версий банков/бирж в **Ещё → Счета и приложения**.
