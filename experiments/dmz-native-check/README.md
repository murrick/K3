# DMZ-MVP-004 — Native CHECK Console

Исследовательская консоль в исходном репозитории KANGER 3.8.0. Актуальный базовый срез — Witness Gate, утверждённый на `5a3c8fbe673ccc5caf2bd1197ca8997a92c80703` и интегрированный в `develop/3.8.0` коммитом `5526a326a975bf439a03ef583c47ea585a85de91` (PR #186). Это **не** продуктовый `dmz Q@revision ...` из обычного командного процессора и не серверный API. Для named-source DMZ см. `distribution/payload/docs/COMMANDS.md`.

## Запуск

В корне checkout используй JDK 21, Git, Bash и (для автоматизированной квалификации) Python 3. Рабочее дерево эксперимента должно соответствовать выбранному HEAD: `run.sh` извлекает Core из текущего Git HEAD, а Java-драйверы читает из текущего каталога эксперимента. Создаётся временная сборка и изолированный `user.home`; они удаляются при завершении. Дистрибутив и внешний runtime не требуются.

```bash
bash experiments/dmz-native-check/run.sh
```

## Команды

| Команда | Действие |
| --- | --- |
| `an`, `x` | Заменить текст фиксированного An (T1) или X (T2). |
| `dmz` | Заменить исходное мнение (T3), начать новую историю; настройки сохраняются. |
| `opinion` | Добавить ещё один ручной входной состав в текущем An/X. |
| `show`, `check` | Собрать отдельный диагностический стек без CHECK / с одним CHECK; не продвигают историю мнений. Это прежний диагностический маршрут, не scoped runtime W-B/W-C. |
| `step` | Обработать одну волну, включая ожидающие матрицы. |
| `run` | Продолжать до насыщения или явной остановки. |
| `opinions`, `history` | Показать активные мнения/ожидающие матрицы и генезис соответственно. |
| `ask ?result(1);` | Изолированный запрос по активным мнениям; не публикует новый An. |
| `limits <checks> <depth> <opinions>` | Три положительных предела вычисления, независимые от предохранителя перебора. |
| `options` | Показать текущий `traversal-budget`. |
| `options traversal-budget N` | Неотрицательный целый лимит посещений на одну команду `run`/`step`; 100000 по умолчанию, 0 — выключить. |
| `reset` | Очистить все блоки, историю и ожидания, вернуть настройки по умолчанию. |
| `exit` | Закрыть исследовательский сеанс. |

В `an`, `x`, `dmz`, `opinion` вводи сентенции KANGER c `;` и заверши блок отдельной строкой `.`. Пустой блок очищает вход соответствующего этажа. Для следующего взаимодействия с теми же активными мнениями меняй только `an` и `x`. Имена и ID временных Mind не являются постоянными адресами мнений.

### Пример 1. Свидетель: структурный вход, CHECK, запрос

```text
an
!@x rel(1,x)->out(x);
.
x
.
dmz
!@a $u rel(a,u);
.
check
run
opinions
ask ?$v out(v);
history
exit
```

Фактический вывод консоли (выдержка; промежуточные диагностические строки опущены):

```text
Native COMPLETED collision=false
P #2 !rel(1.0,%3); owner=T4 semantic=n/a native-inputs=[] generated=true query=false
Observation UNSUPPORTED [dependent witness profile, unsupported production #2]
T4 discarded; T1-T3 rule inventories unchanged
seed #0 -> #1
D [!@a $u rel(a,u);] CHECK physical T4
P [!$v0 out(v0);] Solutions=0 Values=0
  NATIVE #2 P@6 !out(%instance[8, 2]);
  CAUSE !@x rel(1,x)->out(x); T1 joint=1
    DONOR !@a $u rel(a,u); D@3
D [!@a $u rel(a,u);, !$v0 out(v0);] CHECK physical T4
P [!$v0 out(v0);] Solutions=0 Values=0
  NATIVE #3 P@7 !out(%instance[8, 2]);
  CAUSE !@x rel(1,x)->out(x); T1 joint=1
    DONOR !@a $u rel(a,u); D@3
SATURATED for current interaction
OPINION #2 [!@a $u rel(a,u);, !$v0 out(v0);] ACCEPT
ANSWER #2 true Solutions=0 Values=0 Hypotheses=0
GENESIS #0 -> #1 seed An=!@x rel(1,x)->out(x); X=
GENESIS #1 -> #2 accumulate An=!@x rel(1,x)->out(x); X=
GENESIS #2 -> #2 unchanged An=!@x rel(1,x)->out(x); X=
```

Обрати внимание на различие: отдельный `check` здесь возвращает промежуточную `rel(1,u)` и `Observation UNSUPPORTED [dependent witness profile, ...]`. Это прежний диагностический путь, а не отказ квалифицированного runtime. В `run` T3 собирается структурно, без ACCEPT, scoped CHECK выполняется на T4 и материализует `out(u[1])` с фактическим донором T3; detached-экспорт переносит только сентенцию и её связывание, не исторический Cause. В абстрактном запросе TRUE не требует непустого Values.

### Пример 2. Предохранитель перебора и продолжение

```text
an
!@x a0(x)->p(x); !@x a0(x)->~p(x); !@x a1(x)->p(x); !@x a1(x)->~p(x);
.
dmz
!$u a0(u); !$u a1(u);
.
limits 4 100 4
step
an
.
options traversal-budget 8
run
opinions
options traversal-budget 0
run
opinions
history
exit
```

Фактический вывод консоли (выдержка; промежуточные диагностические строки опущены):

```text
SEPARATED native pending matrix #1 -> #0
PENDING
NATIVE COMBINATION [#4@3, #5@3, #7@7, #9@7] -> #2 [!$u a0(u);, !$u a1(u);, !$v0 p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);]
NATIVE COMBINATION [#4@3, #5@3, #6@7, #9@7] -> #3 [!$u a0(u);, !$u a1(u);, !$v0 ~p(v0);, !$v0 p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);]
LIMIT traversal budget visits=8 checks=3 opinions=3
PENDING
OPINION #2 [!$u a0(u);, !$u a1(u);, !$v0 p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);] ACCEPT
OPINION #3 [!$u a0(u);, !$u a1(u);, !$v0 ~p(v0);, !$v0 p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);] ACCEPT
PENDING NATIVE MATRIX #1 4 pairs
NATIVE COMBINATION [#4@3, #5@3, #7@7, #8@7] -> #3 [!$u a0(u);, !$u a1(u);, !$v0 ~p(v0);, !$v0 p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);]
NATIVE COMBINATION [#4@3, #5@3, #6@7, #8@7] -> #4 [!$u a0(u);, !$u a1(u);, !$v0 ~p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);]
SATURATED for current interaction
OPINION #2 [!$u a0(u);, !$u a1(u);, !$v0 p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);] ACCEPT
OPINION #3 [!$u a0(u);, !$u a1(u);, !$v0 ~p(v0);, !$v0 p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);] ACCEPT
OPINION #4 [!$u a0(u);, !$u a1(u);, !$v0 ~p(v0);, !$v0 ~a1(v0);, !$v0 ~a0(v0);] ACCEPT
GENESIS #1 -> #0 SEPARATED native pending matrix An=!@x a0(x)->p(x); !@x a0(x)->~p(x); !@x a1(x)->p(x); !@x a1(x)->~p(x); X=
GENESIS #1 -> #2 compose native [#4@3, #5@3, #7@7, #9@7] An= X=
GENESIS #1 -> #3 compose native [#4@3, #5@3, #6@7, #9@7] An= X=
GENESIS #1 -> #3 compose native [#4@3, #5@3, #7@7, #8@7] An= X=
GENESIS #1 -> #4 compose native [#4@3, #5@3, #6@7, #8@7] An= X=
```

В этой сцене первый `step` формирует матрицу; следующий An пуст. Первый `run` с малым бюджетом останавливается после части из четырёх совместимых композиций (четыре нативные композиции дают три уникальных detached-мнения): `LIMIT traversal budget ...`, затем `PENDING`. Второй `run` продолжает с той же позиции, после чего достигается `SATURATED for current interaction`. Сравни с тем же вводом при `options traversal-budget 0` с самого начала: нативные композиции и генезис совпадают.

Бюджет ограничивает посещения пути поиска, включая отсечённые варианты, а не только число полученных мнений. При паузе не теряются уже завершённые мнения и рёбра генезиса; позиция и исходный An/X начатой матрицы остаются закреплёнными даже при замене текущих An/X. Следующая команда получает новый бюджет. Увеличение, уменьшение или отключение бюджета не меняет семантику законченного прохода. `dmz`, `reset` и `exit` прекращают прежнюю историю/продолжение; это не сохраняемый на диск checkpoint и не возобновляемая после рестарта задача. Другие `LIMIT` (checks/depth/opinions) и `QUIESCENT ... unsupported ...` не равнозначны насыщению. `0` отменяет только traversal-budget, не прочие ограничения; число композиций может расти экспоненциально.

## Наблюдение и семантические границы

`INPUT` описывает входные этажи и нативные записи; `owner` — физический владелец Core. `semantic=S…` — локальная для прохода идентичность обычного замкнутого знакового литерала (`n/a` для неприменимых форм), `inputs` и `native-inputs` различают совпадение смысла и ссылки. `P` — собственные новые записи T4; `Cause`/`joint=N` и вложенные `donor` — действительная AND-группа и её доноры. Альтернативные группы — OR, `CYCLE` завершает рекурсивный путь, `legacy-flat` отмечает историческую одиночную связь. `OLD`, `CROSS`, `INTERNAL` обозначают коллизии старых/межэтажных/новых записей; классификация сепарации также учитывает FIXED-границу. Префикс `?` в нативном дампе может означать отрицательный литерал, см. флаг `query`.

В отдельном `check` `Native COMPLETED` означает завершение Linker/Analyzer; `Observation COMPLETE` — успешное наблюдение в его прежнем, более узком диагностическом профиле. Успешный scoped `run` может обрабатывать разрешённые зависимые свидетели, даже когда отдельный `check` выдаёт `Observation UNSUPPORTED`. Это не синоним насыщения истории мнений. В T4 `PassObservation` сохраняет адреса в области конкретного прохода, классы FIXED/D/P, PRIMARY/GENERATED, пары и полные группы Cause. Общий свидетель может образовать нативную пару, независимые свидетели или разные окружения — нет. Сепарация, отсечение и распределение остатка работают по нативным адресам **до** detached-дедупликации. Две записи с одним Fact могут иметь разные Cause. Фиксированные записи являются опорами, но не составом мнения.

Остаток допускается при хотя бы одной полной доступной AND-группе; неполная группа, несовместимая область и цикл без доступной опоры не создают новую продукцию. Исторический генезис не подменяет актуальный Cause. Дедупликация по точному detached-составу сохраняет отдельные рёбра генезиса. При следующем An локальные декларации создаются заново, новые Cause возникают только нативно. Инвентари нижних этажей проверяются после discard; изоляция обязательна.

Профиль Witness Gate включает локальные и разрешённые зависимые свидетели, повторные позиции, scoped binding и различные окружения, пары, совместимые композиции и повторный запрос. Это не заявка на произвольные зависимые конструкции, групповые коллизии или исполняемые условия/функции: при неподдерживаемой форме, несовместимой области или отсутствии корректного парного снимка консоль сообщает отказ/UNSUPPORTED, не выдумывает пары и не маркирует такой проход как SATURATED. Закреплённые DUMB2-ревизии и серверный транспорт не входят в этот in-memory runtime.

## Квалификация интегрированного профиля

```bash
bash experiments/dmz-native-check/run.sh qualify
bash experiments/dmz-native-check/run.sh projection-boundary
bash experiments/dmz-native-check/run.sh projection
bash experiments/dmz-native-check/run.sh witness-runtime
bash experiments/dmz-native-check/run.sh native-separation
bash experiments/dmz-native-check/run.sh native-cut
bash experiments/dmz-native-check/run.sh native-residue
bash experiments/dmz-native-check/run.sh native-runtime
bash experiments/dmz-native-check/run.sh budget /tmp/dmz-budget-evidence
bash experiments/dmz-native-check/run.sh automate /tmp/dmz-current-evidence
bash experiments/dmz-native-check/reproduce-transport.sh /tmp/dmz-transport-evidence
```

На утверждённом Witness Gate: 24/24 Java, 63/63 автоматизированных сцен, 61/61 сравнений транспорта с сопоставлением физических владельцев, LIVE-T3, W-A/W-B/W-C и budget PASS. Maven `clean verify` на Java 21 — 10/10 модулей. Исторический DMZ CI Java 8 — 50/61 с теми же 11 известными отказами; старые оракулы не переписаны. `DmzSourceSequenceRunner` имеет вариативный диагностический счётчик; парное сравнение 80 семантических наблюдений на одинаковых DUMB2-снимках не выявило регрессии. Это квалификация интегрированного экспериментального профиля, а не выпуск продукта 3.8.0.

## История Gate 0 (сохранённая для воспроизведения)
## DMZ-MVP-004 Gate 0 — native structural staging

The starting checkpoint is `2198ab94826d660dad01d5d9e8275588bb7e9eaf` (Core
`ec5f5018305192a33e870c01cee73b7e46fd67c1`). At that historical checkpoint the runner pinned Core
`70788c36d5c18bcc28cb2dc01bda9da9754014f6`. `SentenceProjection.inject` remains
qualified by ACCEPT; the internal `stage` operation shares native registration
and graph validation, but omits ACCEPT. It is restricted to a quiescent,
private in-memory input overlay owned and discarded by its caller. If staging
fails, the whole input overlay must be discarded; it is not a general-purpose
transaction or an unchecked publication mechanism. The opinion
vocabulary retains detached typed assertions and stages them directly, without
reconstructing parser templates. Historical Cause never travels with input.
CHECK still runs on the child of the fully assembled input floor.

```bash
bash experiments/dmz-native-check/run.sh projection-boundary
bash experiments/dmz-native-check/run.sh projection
bash experiments/dmz-native-check/run.sh residue
bash experiments/dmz-native-check/reproduce-transport.sh /tmp/dmz-gate0-transport-evidence
```

The comparison collects all 61 unchanged opinion scenes. The expected historical
failures are `cut-opposite` and `cut-residual-path`; collection mode does **not**
turn them into passes. The transport is qualified only if the same failures
remain and the output is equivalent, including production, Cause, collisions,
separation, residual distribution and genesis. Technical Mind ID labels may
change solely under a bijective owner mapping within each CHECK; Rule IDs,
physical CHECK depth and the rest of the output must remain identical.
The historical oracle is pinned to
`d9d4edd7586e4134e5e3b7f6c805f73956f90e63` (both Java and Python).
`run.sh qualify-historical` reproduces the original fail-fast
`009c conflict`; `run.sh automate-historical OUTPUT_DIRECTORY` uses that
original 61-scene corpus. `reproduce-transport.sh` uses the pinned Python
oracle for both transports, with the original expected failures.

## DMZ-MVP-004 Gate 0 — approved actual-donor oracle (2026-12-26)

The approved Gate 0 profile uses the architect-approved actual-donor semantics
from Core `65e73e8229f1ab13aaaaf81b1be94e3e78115922`: each Cause contains
only its actual immediate donors, not both sides of a collision. True joint
groups and alternatives retain their original semantics. The eight stale
Java scene expectations and two stale automatic scene expectations are
corrected; no runtime or transport changes. The two new scenes
`cut-opposite-native` and `cut-residual-path-native` verify genuine
antipodal cuts and non-inheritance of a residual whose full donor group
is unavailable. The original 61 input and output traces remain byte-identical
to the pre-oracle structural transport.

```bash
bash experiments/dmz-native-check/run.sh qualify
bash experiments/dmz-native-check/run.sh automate /tmp/dmz-gate0-current-evidence
bash experiments/dmz-native-check/reproduce-transport.sh /tmp/dmz-gate0-legacy-transport
```

Historical Gate 0 qualification: 24/24. Automated opinions: 63/63 (including
24/24 manual opinions, NATIVE DIFFERENCES []). The separate LIVE-T3 control passes. The separate historical
profile remains reproducible with its original failures. See
`CHECKPOINT-GATE-0.md` for the decision, qualification and recovery.
The witness profile at that historical checkpoint was unchanged. For the later integrated qualification see the current profile above.
