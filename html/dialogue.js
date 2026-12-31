/*
 * MIT License
 *
 * Copyright (c) 2021 Dmitry G. Quznetsov
 *
 * Browser boundary for the canonical KANGER command dialogue.
 *
 * The Browser deliberately does not parse, abbreviate, normalize or dispatch
 * operator language. Historical command/query entry points are reduced to one
 * raw dialogue transport. Canonical parsing remains owned by kanger-command on
 * the Server; Core prefixes travel through the same raw envelope and are split
 * from ordinary commands only by the shared Server parser.
 *
 * Canonical response presentation is selected only from the server-supplied
 * canonical_intent marker. Destructive confirmation is also server-guided: the
 * Browser can ask the operator and resend the exact same raw line with one
 * boolean confirmation bit, but never decides by itself which command is
 * destructive.
 */
(function (window) {
    'use strict';

    var installed = false;
    var document = window.document;

    function stringValue(value) {
        return value === null || value === undefined ? '' : String(value);
    }

    function appendText(parent, value) {
        parent.appendChild(document.createTextNode(stringValue(value)));
    }

    function appendLine(parent, value) {
        var row = document.createElement('div');
        row.style.whiteSpace = 'pre-wrap';
        row.textContent = stringValue(value);
        parent.appendChild(row);
        return row;
    }

    function itemIdentity(item, fallback) {
        if (!item || typeof item !== 'object') {
            return stringValue(fallback);
        }
        if (item.origin !== null && item.origin !== undefined) {
            return stringValue(item.origin);
        }
        if (item.name !== null && item.name !== undefined) {
            return stringValue(item.name);
        }
        return stringValue(fallback);
    }

    function listPresentation(data, label) {
        var fragment = document.createDocumentFragment();
        var list = data && Array.isArray(data.list) ? data.list : [];
        if (label) {
            appendLine(fragment, label);
        }
        if (!list.length) {
            appendLine(fragment, 'No items');
            fragment.__kangerHistoryText = fragment.textContent;
            return fragment;
        }
        for (var i = 0; i < list.length; i++) {
            var item = list[i];
            var prefix = item && item.id !== null && item.id !== undefined
                    ? stringValue(item.id) + ': ' : stringValue(i) + ': ';
            appendLine(fragment, prefix + itemIdentity(item, ''));
        }
        fragment.__kangerHistoryText = fragment.textContent;
        return fragment;
    }

    function appendCauseTree(fragment, causes, level) {
        var list = Array.isArray(causes) ? causes : [];
        if (level > 50) {
            appendLine(fragment, new Array(level + 2).join('    ') + '...');
            return;
        }
        var indent = new Array(level + 2).join('    ');
        for (var i = 0; i < list.length; i++) {
            var cause = list[i] || {};
            appendLine(fragment, indent + 'Rule:  '
                    + itemIdentity(cause.rule, ''));
            appendLine(fragment, indent + 'Cause: '
                    + itemIdentity(cause.donor, ''));
            appendCauseTree(fragment, cause.causes, level + 1);
        }
    }

    function appendRuleTree(fragment, tree) {
        var branches = Array.isArray(tree) ? tree : [];
        var rows = branches.length && Array.isArray(branches[0])
                ? branches[0].length : 0;
        for (var i = 0; i < rows; i++) {
            var cells = [];
            for (var j = 0; j < branches.length; j++) {
                if (Array.isArray(branches[j]) && i < branches[j].length) {
                    cells.push(stringValue(branches[j][i]));
                }
            }
            appendLine(fragment, cells.join(' '));
        }
    }

    function treePresentation(data, kind) {
        var fragment = document.createDocumentFragment();
        var list = data && Array.isArray(data.list) ? data.list : [];
        if (!list.length) {
            appendLine(fragment, 'No items');
            fragment.__kangerHistoryText = fragment.textContent;
            return fragment;
        }
        for (var i = 0; i < list.length; i++) {
            var item = list[i] || {};
            var id = item.id !== null && item.id !== undefined
                    ? stringValue(item.id) : stringValue(i);
            if (kind === 'structure') {
                appendLine(fragment, 'Rule ' + id + ': '
                        + itemIdentity(item, ''));
                appendRuleTree(fragment, item.tree);
            } else {
                appendLine(fragment, (kind === 'solution'
                        ? 'Solution ' : kind === 'rule' ? 'Rule ' : 'Statement ') + id + ': '
                        + itemIdentity(item, ''));
                var causes = Array.isArray(item.causes) ? item.causes : [];
                if (!causes.length && (kind === 'base' || kind === 'rule')) {
                    appendLine(fragment, 'Have not solutions variants');
                } else {
                    appendCauseTree(fragment, causes,
                            kind === 'solution' ? 1 : 0);
                }
            }
        }
        fragment.__kangerHistoryText = fragment.textContent;
        return fragment;
    }

    function ruleLevelsPresentation(data) {
        var fragment = document.createDocumentFragment();
        var levels = data && data.schema === 1 && Array.isArray(data.levels)
                ? data.levels : [];
        if (!levels.length) {
            appendLine(fragment, 'No published user transaction levels');
            fragment.__kangerHistoryText = fragment.textContent;
            return fragment;
        }
        for (var i = 0; i < levels.length; i++) {
            var level = levels[i] || {};
            appendLine(fragment, 'Transaction level ' + stringValue(level.level));
            var list = Array.isArray(level.list) ? level.list : [];
            if (!list.length) {
                appendLine(fragment, '    <empty>');
                continue;
            }
            for (var j = 0; j < list.length; j++) {
                var item = list[j];
                var prefix = item && item.id !== null && item.id !== undefined
                        ? stringValue(item.id) + ': ' : stringValue(j) + ': ';
                appendLine(fragment, '    ' + prefix + itemIdentity(item, ''));
            }
        }
        fragment.__kangerHistoryText = fragment.textContent;
        return fragment;
    }

    function basePresentation(data) {
        var fragment = document.createDocumentFragment();
        var list = data && Array.isArray(data.list) ? data.list : [];
        if (!list.length) {
            appendLine(fragment, 'No base statements');
        }
        for (var i = 0; i < list.length; i++) {
            var predicate = list[i] || {};
            var title = predicate.id !== null && predicate.id !== undefined
                    ? stringValue(predicate.id) + ': ' : '';
            title += stringValue(predicate.name || predicate.origin || 'predicate');
            appendLine(fragment, title);
            var statements = Array.isArray(predicate.statements)
                    ? predicate.statements : [];
            for (var j = 0; j < statements.length; j++) {
                var statement = statements[j] || {};
                appendLine(fragment, '    '
                        + stringValue(statement.id) + ': '
                        + stringValue(statement.origin));
            }
        }
        fragment.__kangerHistoryText = fragment.textContent;
        return fragment;
    }

    function valuesPresentation(data) {
        var fragment = document.createDocumentFragment();
        var rows = data && Array.isArray(data.list) ? data.list : [];
        if (!rows.length) {
            appendLine(fragment, 'No values found');
        }
        for (var i = 0; i < rows.length; i++) {
            var cells = Array.isArray(rows[i]) ? rows[i] : [];
            var text = String(i) + ':';
            for (var j = 0; j < cells.length; j++) {
                text += ' ' + stringValue(cells[j].name)
                        + '=' + stringValue(cells[j].value);
            }
            appendLine(fragment, text);
        }
        fragment.__kangerHistoryText = fragment.textContent;
        return fragment;
    }

    function whenPresentation(data) {
        var fragment = document.createDocumentFragment();
        var list = data && Array.isArray(data.list) ? data.list : [];
        if (!list.length) {
            appendLine(fragment, 'No hypotheses');
        }
        for (var i = 0; i < list.length; i++) {
            appendLine(fragment, String(i) + ': '
                    + itemIdentity(list[i], ''));
        }
        fragment.__kangerHistoryText = fragment.textContent;
        return fragment;
    }

    function transactionPresentation(data) {
        var fragment = document.createDocumentFragment();
        if (data && data.description) {
            appendLine(fragment, data.description);
        }
        var level = data && data.transaction !== null
                && data.transaction !== undefined ? data.transaction : '-';
        appendLine(fragment, 'Transaction level ' + stringValue(level));
        if (data && data.empty === true) {
            appendLine(fragment, 'Current level is empty');
        }
        var rejection = data && data.rejection;
        if (rejection && rejection.schema === 1) {
            var kind = stringValue(rejection.kind || data.code);
            var reason = stringValue(data.reason);
            appendLine(fragment, 'Rejected: ' + kind
                    + (reason ? ' [' + reason + ']' : ''));
            if (rejection.target_level !== null
                    && rejection.target_level !== undefined) {
                appendLine(fragment, 'Target transaction level U'
                        + stringValue(rejection.target_level));
            }
            if (rejection.storage !== null
                    && rejection.storage !== undefined
                    && stringValue(rejection.storage)) {
                appendLine(fragment, 'Storage: '
                        + stringValue(rejection.storage));
            }
            var collisions = Array.isArray(rejection.collisions)
                    ? rejection.collisions : [];
            for (var i = 0; i < collisions.length; i++) {
                var collision = collisions[i] || {};
                appendLine(fragment, 'Collision: '
                        + stringValue(collision.left) + ' <> '
                        + stringValue(collision.right));
            }
            var actions = Array.isArray(rejection.actions)
                    ? rejection.actions : [];
            if (actions.length) {
                appendLine(fragment, 'Possible actions:');
            }
            for (var j = 0; j < actions.length; j++) {
                var action = actions[j] || {};
                var command = stringValue(action.command);
                var row = appendLine(fragment, '- '
                        + stringValue(action.id)
                        + (command ? ' [' + command + ']' : '')
                        + ': ' + stringValue(action.description));
                if (command) {
                    row.setAttribute('data-kanger-compose', command);
                    row.title = 'Compose: ' + command;
                    row.style.cursor = 'pointer';
                }
            }
        }
        fragment.__kangerHistoryText = fragment.textContent;
        return fragment;
    }

    function composeSyntax(value) {
        var syntax = stringValue(value);
        var required = syntax.indexOf(' <');
        var optional = syntax.indexOf(' [<');
        var cut = -1;
        if (required >= 0) {
            cut = required;
        }
        if (optional >= 0 && (cut < 0 || optional < cut)) {
            cut = optional;
        }
        return cut < 0 ? syntax : syntax.substring(0, cut) + ' ';
    }

    function helpPresentation(data) {
        var help = data && data.dialogue_help;
        if (!help || help.schema !== 1 || !Array.isArray(help.sections)) {
            return null;
        }
        var fragment = document.createDocumentFragment();
        for (var i = 0; i < help.sections.length; i++) {
            var section = help.sections[i] || {};
            var heading = document.createElement('div');
            heading.style.fontWeight = 'bold';
            heading.style.marginTop = i ? '8px' : '0';
            heading.textContent = stringValue(section.name) + ':';
            fragment.appendChild(heading);
            var commands = Array.isArray(section.commands) ? section.commands : [];
            for (var j = 0; j < commands.length; j++) {
                var command = commands[j] || {};
                var syntaxText = stringValue(command.syntax);
                var composeText = command.compose === null
                        || command.compose === undefined
                        ? composeSyntax(syntaxText) : stringValue(command.compose);
                var row = document.createElement('div');
                var syntax = document.createElement('span');
                syntax.textContent = syntaxText;
                syntax.setAttribute('data-kanger-compose', composeText);
                syntax.title = 'Compose: ' + composeText;
                syntax.style.fontWeight = 'bold';
                row.appendChild(syntax);
                var familySpellings = Array.isArray(command.family_spellings)
                        ? command.family_spellings : [];
                if (familySpellings.length) {
                    appendText(row, '  (' + (familySpellings.length === 1
                            ? 'family spelling: ' : 'family spellings: ')
                            + familySpellings.join(', ') + ')');
                }
                var aliases = Array.isArray(command.aliases)
                        ? command.aliases : [];
                if (aliases.length) {
                    appendText(row, '  (' + (aliases.length === 1
                            ? 'alias: ' : 'aliases: ')
                            + aliases.join(', ') + ')');
                }
                appendText(row, ' — ' + stringValue(command.summary));
                fragment.appendChild(row);
            }
        }
        fragment.__kangerHistoryText = fragment.textContent;
        return fragment;
    }

    function presentationFor(data) {
        if (!data || typeof data !== 'object') {
            return null;
        }
        var intent = stringValue(data.canonical_intent);
        if (intent === 'HELP') {
            return helpPresentation(data);
        }
        if (intent === 'RULE_LEVEL' && data.schema === 1
                && Array.isArray(data.levels)) {
            return ruleLevelsPresentation(data);
        }
        if (intent === 'RULE_TREE') {
            return treePresentation(data, 'rule');
        }
        if (intent === 'RULE_STRUCTURE') {
            return treePresentation(data, 'structure');
        }
        if (intent === 'RULE_STATUS' || intent === 'RULE_SHOW'
                || intent === 'RULE_ALL' || intent === 'RULE_PRODUCED' || intent === 'RULE_BASE'
                || intent === 'RULE_LEVEL') {
            return listPresentation(data, 'Rules');
        }
        if (intent === 'FUNCTIONS' || intent === 'FUNCTION_SHOW'
                || intent === 'FUNCTION_SOURCE') {
            return listPresentation(data, 'Functions');
        }
        if (intent === 'BASE_STATUS') {
            return basePresentation(data);
        }
        if (intent === 'BASE_TREE') {
            return treePresentation(data, 'base');
        }
        if (intent === 'BASE_PREDICATES' || intent === 'BASE_PREDICATE') {
            return listPresentation(data, intent === 'BASE_PREDICATES' ? 'Predicates' : 'Statements');
        }
        if (intent === 'VALUES' || intent === 'VALUES_ORDER') {
            return valuesPresentation(data);
        }
        if (intent === 'SOLUTION_TREE') {
            return treePresentation(data, 'solution');
        }
        if (intent === 'SOLUTIONS' || intent === 'SOLUTION_SHOW') {
            return listPresentation(data, 'Solutions');
        }
        if (intent === 'WHEN_STATUS') {
            return whenPresentation(data);
        }
        if (intent === 'TX_STATUS' || intent === 'TX_START'
                || intent === 'TX_COMMIT' || intent === 'TX_ROLLBACK'
                || intent === 'TX_SQUASH') {
            return transactionPresentation(data);
        }
        return null;
    }

    function confirmationRequired(data) {
        return !!(data && data.result === 'confirmation_required'
                && data.confirmation && data.confirmation.schema === 1);
    }

    function requestConfirmation(prompt, callback) {
        var previous = document.getElementById('kanger-confirmation-overlay');
        if (previous && previous.parentNode) {
            previous.parentNode.removeChild(previous);
        }

        var overlay = document.createElement('div');
        overlay.id = 'kanger-confirmation-overlay';
        overlay.setAttribute('role', 'presentation');
        overlay.style.position = 'fixed';
        overlay.style.left = '0';
        overlay.style.top = '0';
        overlay.style.right = '0';
        overlay.style.bottom = '0';
        overlay.style.zIndex = '2147483647';
        overlay.style.display = 'flex';
        overlay.style.alignItems = 'center';
        overlay.style.justifyContent = 'center';
        overlay.style.background = 'rgba(20, 25, 30, 0.32)';

        var dialog = document.createElement('div');
        dialog.setAttribute('role', 'dialog');
        dialog.setAttribute('aria-modal', 'true');
        dialog.setAttribute('aria-label', 'Confirm operation');
        dialog.style.boxSizing = 'border-box';
        dialog.style.minWidth = '280px';
        dialog.style.maxWidth = '520px';
        dialog.style.padding = '16px';
        dialog.style.border = '1px solid #9da6ae';
        dialog.style.background = '#fff';
        dialog.style.boxShadow = '0 8px 28px rgba(0,0,0,.28)';
        dialog.style.fontFamily = 'helvetica, sans-serif';
        dialog.style.color = '#20262d';

        var message = document.createElement('div');
        message.textContent = stringValue(prompt || 'Confirm operation?');
        message.style.marginBottom = '14px';
        message.style.whiteSpace = 'pre-wrap';
        dialog.appendChild(message);

        var actions = document.createElement('div');
        actions.style.display = 'flex';
        actions.style.justifyContent = 'flex-end';
        actions.style.gap = '8px';

        var cancel = document.createElement('button');
        cancel.type = 'button';
        cancel.textContent = 'Cancel';
        var confirm = document.createElement('button');
        confirm.type = 'button';
        confirm.textContent = 'Confirm';
        confirm.style.fontWeight = 'bold';
        actions.appendChild(cancel);
        actions.appendChild(confirm);
        dialog.appendChild(actions);
        overlay.appendChild(dialog);

        var finished = false;
        function finish(accepted) {
            if (finished) {
                return;
            }
            finished = true;
            document.removeEventListener('keydown', onKeyDown, true);
            if (overlay.parentNode) {
                overlay.parentNode.removeChild(overlay);
            }
            callback(accepted === true);
        }

        function onKeyDown(event) {
            if (event.key === 'Escape' || event.keyCode === 27) {
                event.preventDefault();
                finish(false);
                return;
            }
            if (event.key === 'Enter' || event.keyCode === 13) {
                event.preventDefault();
                finish(true);
            }
        }

        cancel.onclick = function () {
            finish(false);
        };
        confirm.onclick = function () {
            finish(true);
        };
        document.addEventListener('keydown', onKeyDown, true);
        document.body.appendChild(overlay);
        confirm.focus();
    }

    function dispatch(line, callback, confirmed) {
        var raw = stringValue(line);
        var parameters = {
            token: window.token,
            line: raw
        };
        if (confirmed === true) {
            parameters.confirmed = true;
        }
        return window.post({
            context: 'dialogue',
            parameters: parameters
        }, function (data) {
            if (confirmationRequired(data)) {
                var prompt = stringValue(data.confirmation.prompt
                        || data.description || 'Confirm operation?');
                requestConfirmation(prompt, function (accepted) {
                    if (accepted) {
                        window.setTimeout(function () {
                            dispatch(raw, callback, true);
                        }, 0);
                    } else {
                        var cancelled = {
                            result: 'OK',
                            description: 'Cancelled'
                        };
                        if (typeof window.logResponse === 'function') {
                            window.logResponse(cancelled, 'Cancelled');
                        }
                        if (typeof callback === 'function') {
                            callback(cancelled);
                        }
                    }
                });
                return;
            }

            var presentation = presentationFor(data);
            if (typeof window.refreshScreen === 'function') {
                window.refreshScreen(data, presentation);
            } else if (typeof window.logResponse === 'function') {
                window.logResponse(data, presentation);
            }
            if (typeof window.showTransactionLevel === 'function') {
                window.showTransactionLevel(data);
            }
            if (window.KANGER_TECH_STATUS
                    && typeof window.KANGER_TECH_STATUS.refresh === 'function') {
                window.KANGER_TECH_STATUS.refresh();
            }
            if (typeof callback === 'function') {
                callback(data);
            }
        });
    }

    function reassertOwnership() {
        if (!installed) {
            return;
        }
        window.command = dispatch;
        window.query = dispatch;
    }

    function install() {
        if (!window.KANGER_ERROR_BOUNDARY
                || !window.KANGER_ERROR_BOUNDARY.installed) {
            throw new Error('KANGER dialogue transport requires the error boundary');
        }
        if (typeof window.post !== 'function') {
            throw new Error('KANGER dialogue transport requires Browser transport');
        }

        if (!installed) {
            installed = true;
            window.KANGER_DIALOGUE_TRANSPORT = Object.freeze({
                version: 2,
                installed: true,
                dispatch: dispatch,
                reassert: reassertOwnership
            });
        }
        reassertOwnership();
    }

    /*
     * dialogue.js is parser-time code while console.html still declares the
     * historical command/query functions later in the same document. The
     * canonical boundary therefore reasserts ownership after every ready
     * callback. In the static ready-wrapper topology this runs after the
     * console ready callback and immediately before javascript-mode.js captures
     * command() for its one-shot startup migration adapter. A legacy parser can
     * no longer be captured merely because a global function declaration
     * overwrote the earlier canonical assignment.
     */
    function wrapReadyOwnership() {
        if (!window.jQuery || !window.jQuery.fn
                || typeof window.jQuery.fn.ready !== 'function') {
            return;
        }
        var originalReady = window.jQuery.fn.ready;
        window.jQuery.fn.ready = function (callback) {
            return originalReady.call(this, function () {
                var result = callback.apply(this, arguments);
                reassertOwnership();
                return result;
            });
        };
    }

    function observeErrorBoundary() {
        var boundary = window.KANGER_ERROR_BOUNDARY;
        if (boundary && boundary.installed) {
            install();
            return;
        }
        var observed = boundary;
        Object.defineProperty(window, 'KANGER_ERROR_BOUNDARY', {
            configurable: true,
            enumerable: true,
            get: function () {
                return observed;
            },
            set: function (value) {
                observed = value;
                if (value && value.installed) {
                    install();
                }
            }
        });
    }

    wrapReadyOwnership();
    observeErrorBoundary();
}(window));
