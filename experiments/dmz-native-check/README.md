# DMZ-MVP-003 Native CHECK Console

Исследовательская консоль MVP-003 первоначально использовала Core `266f3a58101a42c7fcc3eae50dd7bef5a0681c0d`. Актуальная привязка Core для Gate 0 указана в последнем разделе.
Драйвер собирается отдельно на JDK 21. Скрипт извлекает точные исходники Core из Git во временный каталог, компилирует их и удаляет сборку после завершения приложения. Дистрибутив и внешний runtime не требуются.

```bash
bash experiments/dmz-native-check/run.sh
bash experiments/dmz-native-check/run.sh qualify
```

Команды `an`, `x` и `dmz` заменяют соответствующий входной текст. Вводи утверждения KANGER с `;` и заверши блок строкой с одной точкой. Пустой блок очищает этаж. `show` компилирует и показывает вход без CHECK. `check` собирает новый стек и выполняет один полный CHECK. `reset` очищает все три текста, `exit` завершает сеанс. Ошибку ввода можно исправить заменой блока.

```text
an
!@x q(x) -> s(x);
!@x q(x) -> ~s(x);
.
x
.
dmz
!q(1);
.
show
check
reset
exit
```

`INPUT` показывает этаж каждого исходного утверждения и возвращённую компилятором нативную запись. `owner` берётся из владельца записи Core. `semantic=S…` обозначает локальную для прогона идентичность обычного замкнутого знакового литерала, вычисленную через нативный типизированный дескриптор. `inputs` перечисляет все этажи с таким литералом. Для правил и неприменимых к этому дескриптору форм `semantic=n/a`, а `native-inputs` отображает только явные входные ссылки на ту же нативную запись.

`P` содержит новые собственные записи T4. Каждая строка `Cause` печатает одно нативное основание с правилом и числом совместных доноров `joint=N`. Вложенные строки `donor` показывают записи и этажи доноров, а отступы продолжают обход зарегистрированных Cause. `CYCLE` завершает текущий рекурсивный путь. `legacy-flat` помечает историческую одиночную связь без реконструкции группы. `OLD` — оба участника существовали до CHECK. `CROSS` — новая продукция T4 и запись нижнего этажа. `INTERNAL` — обе записи новые и принадлежат T4. Префикс `?` в нативном дампе может означать отрицательный литерал, см. отдельный флаг `query`.

Статусы `Native COMPLETED` и `Observation COMPLETE` разделены. Первый означает возврат Linker и Analyzer. Второй относится к наблюдаемым материализациям и парным свидетельствам в проверенном профиле. Исполняемые условия и функции показываются как `NOT_RUN / UNSUPPORTED`. Зависимые свидетели, неразрешимые опоры, изменившиеся входные записи в рабочем представлении и непарные свидетельства дают `UNSUPPORTED`. При групповых свидетельствах Core отказывает в парном снимке, консоль показывает доступную группу и не угадывает пары. Обычный CHECK в квалифицированных сценах групповых свидетельств не порождал.

Scope — структурно скомпилированный временный стек в памяти, прямой CHECK без записи запроса и чтение T4 перед discard. Для каждого запуска после discard сверяются инвентари правил T1–T3. Закреплённые DUMB2-ревизии, общий контракт dependent witnesses и последующая классификация мнений относятся к другим этапам.

## Каузальное распределение остатка

`step` обрабатывает текущую волну мнений и ожидающих матриц. `run` продолжает до насыщения или диагностической остановки. `opinions` показывает активные мнения и ожидающие матрицы, `history` выводит генезис. `opinion` добавляет ещё один ручной входной состав, завершаемый точкой. `ask ?result(1);` изолированно выполняет нативный запрос по каждому активному мнению. `limits 200 16 256` задаёт пределы CHECK, глубины и числа известных мнений. `dmz` начинает новую историю. Для следующего взаимодействия с теми же активными мнениями меняй только блоки `an` и `x`.

`options traversal-budget N` задаёт общий лимит посещений нативного перебора на команду `run` или `step` (по умолчанию 100000, `0` отключает лимит). После `LIMIT traversal budget` и `PENDING` следующая команда продолжает перебор с сохранённой позиции в исходном An/X этой матрицы. `options` показывает текущую настройку. Для целевой проверки запусти `bash experiments/dmz-native-check/run.sh budget /tmp/dmz-budget-evidence`.

На живом листе читаются нативные группы Cause. Для отложенной матрицы сохраняются только смысловые ключи фактов и описание отдельных групп. Фиксированные основания проверяются в исходном Mind при снятии графа; в новый Mind переносится только выбранный состав. В полном листе остаток включается, когда доступна хотя бы одна целая группа с опорой на имеющиеся утверждения и фиксированные записи исходного прохода. Поиск относится только к сохранённым группам уже материализованных продукций. Неполная группа и цикл без доступной опоры сами по себе ничего не добавляют. Исходный остаток T3 без текущего Cause наследуется как утверждение. Исторический генезис не используется как текущее основание. Отобранные остаточные факты добавляются на последний этаж выбора перед CHECK.

Мнения дедуплицируются по точному семантическому составу. Старые переключатели остались в MVP-002. Противоречие с An/X блокирует соответствующий вариант. Смешанные матрицы проходят проверку с исходной фиксированной границей. Неподдержанные свидетели и групповые коллизии помечаются явно.

```bash
bash experiments/dmz-native-check/run.sh
bash experiments/dmz-native-check/run.sh qualify
bash experiments/dmz-native-check/run.sh residue
bash experiments/dmz-native-check/run.sh automate /tmp/dmz-mvp-003-evidence
```

## DMZ-MVP-004 Gate 0 — native structural staging

The starting checkpoint is `2198ab94826d660dad01d5d9e8275588bb7e9eaf` (Core
`ec5f5018305192a33e870c01cee73b7e46fd67c1`). The runner now pins Core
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

The current default profile uses the architect-approved actual-donor semantics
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

Current Java qualification: 24/24. Automated opinions: 63/63 (including
24/24 manual opinions, NATIVE DIFFERENCES []). The separate LIVE-T3 control passes. The separate historical
profile remains reproducible with its original failures. See
`CHECKPOINT-GATE-0.md` for the decision, qualification and recovery.
The witness profile is unchanged. Full Maven/JUnit reactor verification
remains outstanding before integration; no merge or push.
