# DMZ-MVP-004 · Gate 0 · Structural T3 staging

Исторический checkpoint до утверждения actual-donor oracle; актуальная точка возврата — [CHECKPOINT-GATE-0.md](CHECKPOINT-GATE-0.md).

Дата: 2026-12-26. Ветка: `experiment/dmz-mvp-004-t3-structural`.

## Восстановление

- Получен и проверен полный `dmz-gate-0.bundle`.
- Исходный checkpoint: `2198ab94826d660dad01d5d9e8275588bb7e9eaf`.
- Исходный Core: `ec5f5018305192a33e870c01cee73b7e46fd67c1`.
- Новый Core: `70788c36d5c18bcc28cb2dc01bda9da9754014f6`. Runner закреплён на нём.
- Merge, push не выполнялись.

## Архитектурный результат

`SentenceProjection.inject` сохраняет прежний qualified ACCEPT-контракт. Новый внутренний `SentenceProjection.stage` использует те же detached snapshots, native RuleAssembly, структурную дедупликацию и проверку stored graph, но не запускает Linker/Analyzer ACCEPT. Допускается только quiescent private in-memory input overlay, не корень, не обычный child с разделяемыми canonical dictionaries и не persistent storage. Вызывающая сторона обязана удалить весь overlay после работы и при отказе staging. Не является unchecked publication или отдельным долговременным transactional API.

`Vocabulary` DMZ хранит detached assertions для прежних смысловых `Fact`-ключей. Ground остаётся ключом точного обычного знакового литерала; снимок переносит типизированную конструкцию, а не сгенерированный parser template. Сохраняется нормализованная строка origin как метка отображения. Причины исходного факта не транспортируются. T3 собирается до нативного CHECK в его дочернем слое; при составлении матриц сохраняется существующая глубина CHECK. Текстовый ввод An/X и исследовательский `check` остаются штатной структурной компиляцией, а не транспортом между Mind.

## Квалификация

| Проверка | Результат |
| --- | --- |
| a→~p, a(1), вход p(1) | PASS: staging сохраняет вход; на T4 две CROSS-коллизии (T4/T3 и T4/T2), Cause и продукция совпадают с прежней загрузкой |
| t→q, вход t(1) | PASS: T3 без продукции; T4 `q(1)` с одиночным Cause от `t(1)`; обычный inject, как прежде, запускает вывод в T3 |
| Guard/дубликаты/изоляция | PASS: запрет root/shared/busy target, нативная дедупликация, discard родительского инвентаря |
| Typed projection | PASS: положительные/отрицательные, nullary, NUMERIC/STRING/BLOB/DATE/INTERVAL/SET, локальный граф и canonical identity |
| 24 ручные сцены | 24/24 (NATIVE DIFFERENCES []) |
| LIVE-T3 | PASS |
| 61 автоматизированная сцена | 59/61 и до, и после; отклонены только `cut-opposite`, `cut-residual-path` |
| Сравнение входов | 61/61 byte-identical |
| Сравнение трасс | 16/61 byte-identical; 61/61 совпали после bijective mapping только D/P Mind IDs внутри каждого CHECK. Порядок владельцев, Rule IDs, физическая глубина CHECK и весь остальной текст сохранены |
| Fail-fast `Qualification` | прежний `009c conflict`, выход 1; baseline / candidate byte-identical |
| KangerTestRunner set_ | 143/143 основных логических проверок, выход 0, включая штатные последующие console/lifecycle проверки |
| GroupedCauseRunner | 285/285, включая DUMB2 |

Квалификация выполнена локальным компилятором JDK 21.0.13.1 (модуль `jdk.compiler`, shell launcher отсутствует), штатными Java entrypoints и `reproduce-transport.sh`. Maven/JUnit не установлены; полный `mvn clean verify` с JUnit не пройден в этом окружении и остаётся внешним Gate перед интеграцией.

## Прежние несогласования — не изменять oracle

Изменение регистрации actual donor `65e73e82` остаётся источником ранее установленных расхождений: `009c conflict` — одиночные фактические опоры прямого и обратного вывода, `cut-opposite` — отсутствует прежнее ребро к антиподу и отсечение, `cut-residual-path` — сохраняется основание ветви `~t(1)` и появляется остаточная продукция `u(1)`. На данном шаге не изменялись ни DMZ-ожидания, ни donor registration, ни свидетельский профиль.

## Architecture Task Stack

- PARENT/TASK: `DMZ-MVP-004 / Gate 0` — заменить старый транспорт после переноса REV-015 A.
- PUSH: native structural loading of T3; WHY: ACCEPT во время сборки нарушал границу T3/T4; BASELINE: `2198ab94`.
- EXIT: оба минимальных контроля и transport equivalence по прежним 61 сценам, включая известные отклонения; выполнено.
- POP: structural loading blocker снят; замена транспорта выполнена и квалифицирована относительно прежней границы CHECK.
- RETURN/TOP: `DMZ-MVP-004 / Gate 0`. Транспортный результат PASS, общий historical-oracle статус остаётся не полностью GREEN. Не расширять эту задачу автоматически: отдельно согласовать судьбу трёх уже известных donor-related расхождений и провести полный reactor verify до merge/push.

## Воспроизведение

```bash
bash experiments/dmz-native-check/run.sh projection-boundary
bash experiments/dmz-native-check/run.sh projection
bash experiments/dmz-native-check/run.sh residue
bash experiments/dmz-native-check/reproduce-transport.sh /tmp/dmz-gate0-transport-evidence
```

Скрипт сравнения допускает только ожидаемые два отказа unchanged oracle; не превращает их в PASS. При любом другом расхождении транспортная квалификация прекращается.
