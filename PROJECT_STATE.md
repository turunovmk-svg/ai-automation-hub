# PROJECT_STATE.md — AI Automation Hub (актуально на 2026-12-14, AH-FULL-AUDIT-01)

> Этот файл — компактный актуальный снимок после полной ревизии. Он не заменяет
> PROJECT_STATUS.md / CURRENT_HANDOFF.md (подробная история), но фиксирует
> проверенные факты на момент аудита. Секреты здесь не хранятся.

## Канонический рабочий репозиторий (операционно)

- Рабочий клон: `/tmp/ai-automation-hug-reconstruction`
- Ветка: `circleci/cloud-build-config`
- HEAD (закоммичено): `9bfaf7b507371ec2b2161557292ab1df763e72c6`
  («fix: simplify workflow without cache», 2026-12-10)
- Remote GitHub `circleci/cloud-build-config` = тот же SHA (проверено `ls-remote`).
- Эти 10 файлов имеют незакоммиченные правки (сохранены патчем в Stage-2 архиве,
  см. ниже): VaultCrypto.kt, IntegrationChecker.kt, TikTokPublisher.kt,
  HttpEngine.kt, ScriptRunnerWorker.kt, AiScreen.kt, BrowserScreen.kt,
  HomeScreen.kt, IntegrationsScreen.kt, StepEditDialog.kt.
  Плюс untracked: `build-apk.sh`, `gradle/wrapper/gradle-wrapper.jar`.
- Ветка GitLab `circleci/cloud-build-config` (`8262a7c9…`) — предок HEAD hug
  (HEAD впереди на 7 коммитов). Локальная ветка `work/recover-local-progress`
  (`77d5d4d1…`) **не запушена**: GitLab видит только предка `2541985d…`.

## Две несовместимые истории (важно, не «отставание»)

В проекте существуют **две независимые корневые истории** без общего предка:

| Линия | Корень | Ветки | Что внутри |
|---|---|---|---|
| A («старая» f958…) | `f9580ead…` (2026-11-21) | GitHub `main` `991d9fb1…`, GitLab `main` `8672e0f7…`, `feature/product-completion-100` `ce6085c5…`, `fix/overhaul-116-compose-compile` `53ff259c…`, `ci/gitlab-free-apk-build` `a1d5c6e8…` (585 коммитов), локальный `feature/product-completion-100` `fb877f3b…` (57 коммитов) | Полный `backend/` (D1/workflow engine, 368 тестов), `llama-diagnostic`, instrumented-тесты, `gradle-wrapper.jar` присутствует |
| B («новая» f62e…) | `f62ea4a8…` (2026-12-07) | hug `circleci/cloud-build-config` `9bfaf7b5…` (550 коммитов), hug `master` `61a22c89…` (3), hug `work/recover-local-progress` `77d5d4d1…` (9, локально) | Android-приложение (60 kt main + 33 теста), компактный `backend/worker` (1 файл + migrations), документация состояния, CI-конфиги; **`gradle-wrapper.jar` отсутствует в HEAD** |

Дерево hug-HEAD по Android-коду совпадает с деревом GitHub `main`
(различия только: нет `backend/`, нет `llama-diagnostic`, нет wrapper-jar,
добавлены 8 служебных .md). Полное слияние линий A и B не выполнялось и не
планируется в рамках аудита — требуется отдельное архитектурное решение.

**Оговорка:** «канонический» здесь означает операционно используемый клон
аудита. Источником истины для кода линии A остаются GitHub/GitLab remotes;
для линии B — hug-клон и его bundle в Stage-2 архиве.

## Состояние сборки и тестов (проверено 2026-12-14 локально)

- Локальная среда: Gradle 8.11.1 (wrapper присутствует локально в рабочем
  дереве), JDK 17, Android SDK `/opt/android-sdk` (compileSdk 34).
- Backend линии A (`/tmp/ai-automation-hub-reconstruction/backend`):
  **368 тестов, все проходят** (`node --test tests/*.test.js`).
- Worker линии B (`backend/worker`): тест `credential-guard.test.mjs`
  **падает до запуска** — `ERR_NO_TYPESCRIPT`: тест импортирует `../src/index.ts`,
  а `node --experimental-strip-types` не обрабатывает TS enum в этом файле.
  Это дефект конфигурации теста, не проверенный результат логики.
- Android: локальная сборка **не выполняется по решению пользователя**
  (2026-12-14). Единственный фактический запуск был прерван пользователем
  на раннем этапе; частичный `app/build` удалён, итогового APK нет.
  Подтверждено только: `./gradlew --version` = Gradle 8.11.1, JVM 17.
  Статус компиляции Android-кода этим не доказан.

## CI/CD — проверенные блокеры

1. **GitHub Actions**: все последние запуски (push на
   `circleci/cloud-build-config`, 2026-12-09/10) завершаются за 3–4 секунды
   с `failure` без единого шага (`no-steps`) — задача не стартует. Это
   pattern биллингового лимита аккаунта (spending limit), а не ошибка
   workflow: синтаксис `build-apk.yml` корректен, job `android_build`
   создаётся, но раннер не выделяется. Бесплатно это не лечится из кода.
2. **GitLab CI**: квота исчерпана (по PROJECT_STATUS.md: `ci_quota_exceeded`).
   Конфиг `.gitlab-ci.yml` запускает Android-проверку только при
   `RUN_VERIFICATION=true`, `[verify]` в сообщении или теге — корректная
   защита от сжигания квоты.
3. **Дополнительный дефект линии B**: в HEAD hug отсутствует
   `gradle-wrapper.jar` (в линии A он есть). Свежий клон линии B не сможет
   запустить `./gradlew`, пока jar не будет закоммичен. Локально jar
   присутствует как untracked и сохранён в Stage-2 архиве.

## Ограничения (не нарушаются аудитом)

- `main` не изменяется; merge и release не выполняются.
- Приватные репозитории не публикуются.
- Телефонные тесты не проводятся до готовности приложения и явного разрешения.
- Платные сервисы не подключаются.
- Уникальные данные не удаляются без резервной копии (проверено bundles+патчи).

## Stage-2 сохранение (резервные копии)

`/var/minis/shared/ai-automation-hub/audit-20261214-185656/`:

- `bundles/` — git-bundle всех 6 клонов (`--all`), SHA256SUMS.txt, heads-листинги.
- По каждому клону: `diff-HEAD.patch` (полный diff незакоммиченных правок),
  `status.txt`, `untracked.txt`, копии untracked-файлов (проверено хэшами).
- `final-apks/` — итоговые debug-APK hug и github (идентичны, sha256 `f5274da7…`).
- `backup-files/` — два `.kt.backup` файла из hug (отличаются от текущих .kt).

## Выполненная очистка (Stage 3, 2026-12-14)

Удалено только пересоздаваемое (3,84 ГБ): hfrender-*/pip-* кэши приложения,
`app/build` трёх клонов (APK сохранены), `backend/node_modules` двух клонов
A-линии (восстанавливается `npm ci`), точный дубль `app-debug-104.apk`
(sha256 = 103), временные audit bare-репозитории.
**Не удалялись:** Gradle caches и npm _npx (нужны сборке), NDK/Python/torch,
исходники, `.git`, документация, уникальные APK.

## Следующие конкретные шаги

1. Решить судьбу двух историй (A vs B): merge-strategy или выбор одной линии.
2. Закоммитить `gradle-wrapper.jar` в линию B (и подтвердить push ветки).
3. Починить worker-тест (`ERR_NO_TYPESCRIPT`) — заменить import TS или
   запускать через tsx/vitest.
4. Восстановить незакоммиченные правки hug (10 файлов) осознанно: часть из
   них (HttpEngine DNS, ScriptRunnerWorker.onStopped) выглядит как откат
   security-фич — требуется ревью перед коммитом.
5. Для облачной сборки: решить вопрос биллинга GitHub Actions или квоты
   GitLab. Локальные сборки не выполняются по решению пользователя.
6. Не запускать телефонные тесты до готовности по PREBUILD_READINESS.md.
