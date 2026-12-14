# GITHUB CLEANUP INVENTORY — Инвентаризация перед очисткой

Дата: 2026-12-07
Репозиторий: turunovmk-svg/ai-automation-hub

## 1. GitHub Actions Workflows

| ID | Имя | Состояние | Путь | Создан |
|---|---|---|---|---|
| 426086374 | Build Debug APK and Test Backend | active | .github/workflows/build-apk.yml | 2026-11-21 |
| 430690845 | Build Llama Diagnostic Debug APK | active | .github/workflows/build-llama-diagnostic.yml | 2026-11-25 |

Оба workflow **активны**. Триггеры: push + pull_request на ветки. Это вызывает дублирование: каждый коммит порождает два runs (push + PR).

## 2. Последние запуски (100 из 536 total)

Все недавние запуски (Run #307–#382) на ветке `fix/overhaul-116-compose-compile`:
- **Статус:** все `completed`
- **Conclusion:** 대부분 `failure`,一些 `cancelled`
- **Длительность:** 2–3 секунды (мгновенный сбой — компиляция не проходит)
- **Причина:** ошибки компиляции Kotlin (102 ошибки `^e:`), см. LOCAL-STATE-REPORT.md

Нет **успешных** запусков в недавней истории. Последние успешные GitHub CI запуски были ранее (до кризиса компиляции).

Запуски `Build Integrated AI Automation Hub APK` (runs #137–#154) — тоже все failure/cancelled.

## 3. Артефакты (100 шт., ~1.29 GB)

Все истекают 2026-12-13. Типы:
- `ai-automation-hub-debug-<short-sha>` (~16 MB каждая) — APK из неудачных сборок
- `llama-diagnostic-debug-apk` (~9.9 MB каждая) — лима диагностика

**Критически重要:** все артефакты относятся к **неудачным** сборкам (все runs failure/cancelled). Нет подтверждённых успешных APK на GitHub.

## 4. Сверка с GitLab "a1d5c6e8"

GitLab ветка `ci/gitlab-free-apk-build`, коммит `a1d5c6e8` — **успешная сборка** (прошла compile, тесты, lint, assembleDebug, проверила libllama-diagnostic.so). Эта сборка существует **только в GitLab**, не зеркалирована на GitHub.

GitHub и GitLab — разные репозитории с разными CI. Успешная GitLab сборка не отражена в GitHub artefacts.

## 5. Сохранённые копии исходников

- Локальный репозиторий: `/tmp/ai-automation-hub-reconstruction` (HEAD fb877f3, ветка feature/product-completion-100)
- GitLab репозиторий: turunovmk-svg/ai-automation-hub (ветки main, feature/product-completion-100, fix/overhaul-116-compose-compile, ci/gitlab-free-apk-build, ci/android-quality-gate)
- Нет подтверждённого успешного APK ни на GitHub, ни локально (сборка локально не проходит)

---

## План безопасной очистки (Task A)

### Артефакты для удаления (все неудачные сборки):
Все 100 артефактов относятся к failed/cancelled runs. Ни один не является подтверждённо рабочим APK. Можно удалять старые, сохраняя несколько самых свежих для возможной диагностики.

### Workflows:
Оба workflow активны и вызывают дублирующие сборки (push + PR на одну ветку = 2 runs). Требуется проверка триггеров перед любыми изменениями.

### Запрещено (согласно инструкции):
- Не удалять репозиторий, исходный код, теги, Releases, ветки, коммиты
- Не удалять рабочие изменения или переписывать историю Git
- Не удалять единственную подтверждённую рабочую сборку (таковой на GitHub нет)
- Не включать платный биллинг или запускать новые GitHub Actions
- Не делать массовое удаление без проверки каждого объекта
- Не печатать токены/секреты

---

## Task B — RELEASE READINESS AUDIT (после очистки)

Следует за Task A. Основные выводы из предыдущего аудита:

- Локальная ветка `feature/product-completion-100` (fb877f3) **отстаёт** от GitLab `ce6085c5` на 8 коммитов OVERHAUL-115 (исправления импортов)
- 102 ошибки компиляции локально (требуют исправления)
- `.gitlab-ci.yml` существует только в GitLab ветке `ci/gitlab-free-apk-build`
- Нужно исправлять дефекты группами с тестами, не использовать GitHub Actions, экономь GitLab минуты
