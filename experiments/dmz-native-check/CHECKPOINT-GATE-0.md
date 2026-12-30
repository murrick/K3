# DMZ-MVP-004 Gate 0 — утверждённый actual-donor oracle

Дата: 26.12.2026. Ветка: `experiment/dmz-mvp-004-t3-structural`.
Архитектор утвердил предложение оракула: «Утверждаем и фиксируем!»

## Baseline и решение

- Перенос REV-015 A: `2198ab94826d660dad01d5d9e8275588bb7e9eaf`, Core `ec5f5018305192a33e870c01cee73b7e46fd67c1`.
- Нативное структурное staging T3: Core `70788c36d5c18bcc28cb2dc01bda9da9754014f6`, DMZ `d9d4edd7586e4134e5e3b7f6c805f73956f90e63`. См. исторический [CHECKPOINT-T3-STRUCTURAL.md](CHECKPOINT-T3-STRUCTURAL.md).
- Изменение регистрации actual donor `65e73e8229f1ab13aaaaf81b1be94e3e78115922` уже находится в Core: Rule → OR Cause → AND фактические непосредственные доноры. Коллидирующий антипод не обязательно донор.
- До изменения: 24/24 Java сцен. После него и на актуальном Core: 16/24, ровно 16 старых assertions Cause в восьми сценах. Все остальные прежние проверки сохраняются. Полная диагностическая трасса после 65e73e82 и на актуальном Core побайтно одинакова.
- В Java 009c, 009f A/B direct/reverse и трёх duplicate cases проверять точные одиночные фактические опоры, basis/owner, прежние P, коллизии и membership. Истинные AND и OR проверки не меняются.
- В cut-opposite: p←t←a и ~t←~p←c — полные области, две коллизии, cut=[]; ранее ложное совместное ребро к антиподу не воспроизводится.
- В cut-residual-path: u←~t←~p←c; три прежние комбинации, u только в (~t,~p). Неполная группа не является полным основанием.
- Добавлены cut-opposite-native (~p→p: реальный cut) и cut-residual-path-native ((~p && a)→p, p→u: действительное отсечение ~p лишает группу полноты, u не наследуется). Ни алгоритм сепарации, ни распределение остатка, ни Core не изменены.

## Квалификация

| Проверка | Результат |
| --- | --- |
| Java fail-fast (новый оракул) | 24/24 PASS |
| Автоматизированный корпус (новый оракул) | 63/63 PASS, включая 24/24 ручных, NATIVE DIFFERENCES [] |
| Первоначальные 61 сцена нового оракула vs pre-oracle structural transport | 61/61 входов и 61/61 выходов byte-identical |
| Два новых истинных cut-контроля | 2/2 PASS |
| LIVE-T3 (отдельный контроль) | PASS |
| Исторический Java oracle | fail-fast 009c conflict, как прежде |
| Исторический transport oracle | прежние 59/61 в обоих транспортах, только cut-opposite и cut-residual-path; прежние 61/61 с точной owner mapping |
| Core logic runner (на том же Core в предыдущем checkpoint) | 143/143 |
| GroupedCauseRunner (тот же Core, включая DUMB2) | 285/285 |
| Full Maven/JUnit reactor | НЕ выполнен — Maven/JUnit недоступны; требуется перед интеграцией |

Новая квалификация проведена штатными run.sh и reproduce-transport.sh на JDK 21.0.13.1 (shell javac отсутствует, использован launcher модуля jdk.compiler). Старый Python и Java оракулы извлекаются из точного Git revision d9d4edd7; оригинальные файлы доступны без реконструкции. Никаких изменений runtime-файлов по сравнению с d9d4edd7. Merge/push не выполнялись.

## ATS (техническая точка возврата; авторитетный единый стек — CORE RECOVERY §32)

- POP native structural T3 loading: ACCEPT-блокер снят на 70788c36, native transport d9d4edd7, оба граничных минимальных контроля и transport equivalence PASS.
- POP actual-donor review: WHY — оставшиеся 009c/cut расхождения; BASELINE d9d4edd7; EXIT — диагностировать, утвердить и квалифицировать точные ожидания с истинными cut-контролями. Выполнено; RETURN DMZ-MVP-004 / Gate 0.
- Gate 0: семантика и транспорт PASS в обычном квалифицированном профиле. До merge/push обязателен полный reactor verify. Не объявлять более широкий witness profile квалифицированным.
- TOP TASK: DMZ-MVP-004. WHY: квалифицировать нативную DMZ на актуальном Core, включая пересогласованные конструкции с u-переменными. BASELINE: текущий коммит, Core 70788c36, DMZ §27. EXIT: квалификация пересогласованного witness-профиля, обычного профиля и native CHECK; обязательная полная reactor квалификация до интеграции. RETURN: общий цикл DMZ/SMART (групповые коллизии, федерация, детонатор, интеграция по отдельному согласованию). NEXT: согласовать и выполнить следующий Gate свидетельского профиля с локальной идентичностью в конструкции; не требовать старой межпродукционной идентичности, не менять Core без отдельного доказанного блокера.
- Сохранить оставшиеся открытые вопросы Core в backlog; данная квалификация не закрывает их автоматически.

## Воспроизведение

```bash
bash experiments/dmz-native-check/run.sh qualify
bash experiments/dmz-native-check/run.sh automate /tmp/dmz-gate0-current
bash experiments/dmz-native-check/run.sh qualify-historical
# предыдущая команда ожидаемо завершится с кодом 1
bash experiments/dmz-native-check/reproduce-transport.sh /tmp/dmz-gate0-historical
```

Старый historical профиль не считается зелёным и не подменяет текущий. Полный bundle сохраняет исходные Core и DMZ, оба оракула и историю. Архитектурные источники — CORE RECOVERY §§28,31,32 и DMZ §§22.5,23.6,27.
