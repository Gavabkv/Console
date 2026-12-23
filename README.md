# Консоль для Android

**Консоль** — нативный Android-порт (форк) консоли **[Aspia](https://github.com/dchapyshev/aspia) 2.7.0** для удалённого управления рабочим столом. Написан на Kotlin с Jetpack Compose, без WebView и без сторонних SDK.

> **Благодарность:** огромное спасибо **Дмитрию Чапышеву** ([Dmitry Chapyshev](https://github.com/dchapyshev)) — автору оригинальной программы [Aspia](https://github.com/dchapyshev/aspia) — за созданный проект, протокол и серверную часть. Этот Android-порт не существовал бы без его работы.

<p align="center">
  <img src="docs/icon.png" width="160" alt="Иконка приложения">
</p>

## Возможности

- **Адресная книга Aspia (`.aab`)** — открытие через системный выбор файла, зашифрованные (с запросом пароля) и незашифрованные книги, наследование настроек и учётных данных от групп, конфигурация роутера, список компьютеров.
- **Подключение напрямую** (`адрес:порт`) **и через Aspia Router/Relay по ID хоста**.
- **Протокол Aspia**: SRP-6a аутентификация, ChaCha20-Poly1305, X25519, Blake2b/Blake2s, scrypt (для `.aab`), Zstd-видео, декодирование курсора. Проверено с хостом Aspia 2.7.0.4866.
- **Удалённый рабочий стол**: просмотр и управление (сессия `DESKTOP_MANAGE`), поток видео в нативном разрешении хоста, быстрый декодер Zstd с таблицами преобразования цвета (RGB565 → ARGB).
- **Режим тачпада**: относительное движение курсора, тап — левый клик, долгое нажатие — правый клик, двойной тап с перетаскиванием — левая кнопка с перетаскиванием, два пальца — правый клик, прокрутка колесом, масштаб 1×–4× щипком, панорамирование и автоматическое следование за курсором.
- **Буфер обмена**: автоматическая двусторонняя синхронизация текста (при возврате в приложение и получении фокуса — из-за ограничений Android на чтение буфера в фоне).
- **Две клавиатуры**:
  - **«Клавиши»** — экранная клавиатура со всеми системными клавишами: Esc, F1–F12, PrtSc, Pause, Ins, Home, PgUp, Del, End, PgDn, Tab, Caps, Num, ScrLk, Menu, стрелки, цифры, буквы, Shift/Ctrl/Win/Alt, Пробел, Backspace, Enter. Модификаторы «липкие» — можно отправлять сочетания вроде Ctrl+C, Ctrl+V, Alt+Tab. Быстрые кнопки: ПКМ, 1×, Ctrl+Alt+Del, «Клав. Android», «Скрыть».
  - **«Клав.»** — стандартная клавиатура Android для ввода текста.
- **Индикатор свежести и пинга** — показывает оценку возраста картинки (время с последнего полученного кадра + измеренная задержка; зелёный до 0,5 с, жёлтый до 1,5 с, красный дальше) и измеренный пинг до хоста.
- **Русский интерфейс**, название приложения «Консоль».

Не реализовано: чат, передача файлов, звук, системная информация, диспетчер задач.

## Скриншоты

| Верхняя панель | Экранная клавиатура «Клавиши» | Клавиатура Android |
|:---:|:---:|:---:|
| ![Верхняя панель](docs/topbar.png) | ![Клавиатура «Клавиши»](docs/keyboard.png) | ![Клавиатура Android](docs/android-keyboard.png) |

## Требования

- Android 8.0 (API 26) и выше.
- Хост Aspia 2.7.0 (поддерживаются хосты 2.x, начиная с 2.3).
- Для сборки: JDK 17, Android SDK Platform 36, Build-Tools 35.0.0+.

## Сборка

```bash
./gradlew assembleDebug
```

Готовый APK: `app/build/outputs/apk/debug/app-debug.apk`.

Для Android Studio достаточно открыть папку проекта — `local.properties` с путём к SDK создастся автоматически. При сборке из командной строки задайте `ANDROID_HOME` или создайте `local.properties`:

```properties
sdk.dir=/path/to/Android/Sdk
```

### Release-сборка

Release-сборка подписывается, если заданы параметры ключа. Создайте в корне проекта файл `keystore.properties` (он в `.gitignore`):

```properties
storeFile=keystore/aspia-console.jks
storePassword=пароль_хранилища
keyAlias=aspia-console
keyPassword=пароль_ключа
```

или задайте переменные окружения `ASPIA_KEYSTORE_FILE`, `ASPIA_KEYSTORE_PASSWORD`, `ASPIA_KEY_ALIAS`, `ASPIA_KEY_PASSWORD`.

```bash
./gradlew assembleRelease
```

Результат: `app/build/outputs/apk/release/app-release.apk`. Без параметров подписи собирается `app-release-unsigned.apk`.

Ключ подписи, `keystore.properties`, `local.properties`, адресные книги и APK в репозиторий не попадают.

## Тесты

```bash
./gradlew testDebugUnitTest
```

Юнит-тесты (криптография, формат `.aab`, разбор протокола) работают без внешнего хоста. Интеграционные тесты включаются переменными окружения и подключаются к реальному хосту Aspia:

| Переменная | Назначение |
|---|---|
| `ASPIA_TEST_DIRECT_HOST`, `ASPIA_TEST_DIRECT_PORT` | Прямое подключение к хосту |
| `ASPIA_TEST_ROUTER_HOST`, `ASPIA_TEST_ROUTER_PORT` | Адрес Aspia Router |
| `ASPIA_TEST_ROUTER_USER`, `ASPIA_TEST_ROUTER_PASS` | Учётные данные роутера |
| `ASPIA_TEST_HOST_ID` | ID хоста в роутере |
| `ASPIA_TEST_USER`, `ASPIA_TEST_PASS` | Учётные данные хоста |
| `ASPIA_TEST_AAB` | Путь к реальной адресной книге `.aab` |
| `ASPIA_TEST_MOUSE=1` | Тест движения курсора (двигает курсор на хосте) |
| `ASPIA_TEST_CLIPBOARD=1` | Тест буфера обмена (пишет в буфер обмена хоста) |

## Структура проекта

```
app/src/main/java/ru/gavabkv/console/
├── MainActivity.kt            точка входа, выбор файла, синхронизация буфера обмена
├── MainViewModel.kt           состояние: книга, пароль, сессия
├── addressbook/AddressBook.kt разбор .aab, расшифровка, наследование
├── crypto/Crypto.kt           Blake2b/2s, ChaCha20-Poly1305, X25519, scrypt
├── net/
│   ├── AspiaChannel.kt        фрейминг канала
│   ├── ClientAuthenticator.kt SRP-6a, версии, типы сессий
│   ├── RouterConnector.kt     подключение через Router/Relay по ID
│   └── DesktopSession.kt      видеопоток, ввод, буфер обмена
├── proto/                     protobuf wire-формат и сообщения Aspia
├── video/
│   ├── ZstdVideoDecoder.kt    декодирование кадров и курсора
│   └── CursorDecoder.kt       формы курсора
└── ui/
    ├── AddressBookScreen.kt   список групп и компьютеров
    ├── SessionScreen.kt       экран сессии, верхняя панель, индикатор свежести
    ├── DesktopView.kt         тачпад, масштаб, прокрутка, отрисовка кадров
    ├── SessionController.kt   управление сессией и буфером обмена
    ├── SpecialKeyboard.kt     экранная клавиатура «Клавиши»
    ├── KeyMap.kt              коды клавиш Android → USB HID
    └── Theme.kt               тёмная тема
```

## Протокол

Реализация протокола Aspia написана на Kotlin/JVM без нативных библиотек, кроме `zstd-jni` и BouncyCastle:

- protobuf wire-формат — собственный минимальный кодек (`proto/Proto.kt`, `proto/Messages.kt`);
- рукопожатие: `ClientHello`/`ServerHello`, SRP-6a (`SrpIdentify`, `SrpClientKeyExchange`, `SrpServerKeyExchange`), проверка версии и типа сессии;
- шифрование канала: ChaCha20-Poly1305 с ключом из SRP/X25519, Blake2b/Blake2s;
- адресная книга: scrypt + ChaCha20-Poly1305, наследование конфигурации групп;
- видео: Zstd-кадры, RGB565, декодирование форм курсора;
- ввод: клавиатура (USB HID-коды), мышь (абсолютные/относительные координаты), флаги CapsLock/NumLock;
- буфер обмена: текстовые события в обе стороны.

## Безопасность

- Приложение не содержит телеметрии и не обращается в сеть, кроме выбранного хоста или роутера.
- Пароль адресной книги не сохраняется; в `SharedPreferences` хранится только URI последней открытой книги.
- Трафик шифруется на уровне протокола Aspia (SRP + ChaCha20-Poly1305).
- Не коммитьте `keystore/`, `keystore.properties`, `local.properties`, файлы `.aab` и `.apk` — они исключены в `.gitignore`.

## Ограничения

- На Android 10+ приложение не может читать буфер обмена в фоне, поэтому синхронизация выполняется при возврате в приложение и получении фокуса.
- Некоторые сборки Android 16 (эмулятор) разрывают TCP-соединения приложения при уходе в фон; на телефонах сессия сохраняется.
- Сессия запрашивается в режиме управления (`DESKTOP_MANAGE`), без просмотра «только чтение».

## Благодарности

- **Дмитрий Чапышев ([Dmitry Chapyshev](https://github.com/dchapyshev))** — автор оригинальной программы [Aspia](https://github.com/dchapyshev/aspia), её протокола и серверной части. Спасибо за отличный проект и открытый исходный код.

## Лицензия

Проект распространяется под лицензией **GNU GPL v3** — см. [LICENSE.md](LICENSE.md). Это неофициальный порт (форк) консоли [Aspia](https://github.com/dchapyshev/aspia) (Copyright © Dmitry Chapyshev), не связанный с авторами оригинального проекта. Исходный код Aspia 2.7.0 распространяется под GPLv3.
