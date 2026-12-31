#!/usr/bin/env python3
"""Qualify the version-local customer documentation contract.

The checks intentionally derive customer-visible surfaces from their canonical
sources instead of maintaining a second hand-written list in CI.
"""
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parent.parent
PAYLOAD = ROOT / "distribution" / "payload"
ADMIN = PAYLOAD / "README.md"
COMMANDS = PAYLOAD / "docs" / "COMMANDS.md"
UI = PAYLOAD / "docs" / "UI_CONSOLE.md"


def fail(message: str) -> None:
    print(f"DOCUMENTATION_FAIL {message}", file=sys.stderr)
    raise SystemExit(1)


def text(path: Path) -> str:
    if not path.is_file():
        fail(f"missing {path.relative_to(ROOT)}")
    return path.read_text(encoding="utf-8")


def require(haystack: str, needle: str, owner: str) -> None:
    if needle not in haystack:
        fail(f"{owner} does not document: {needle}")


def require_ci(haystack: str, needle: str, owner: str) -> None:
    if needle.casefold() not in haystack.casefold():
        fail(f"{owner} does not document: {needle}")


admin = text(ADMIN)
commands = text(COMMANDS)
ui = text(UI)

# Product version is owned by distribution/VERSION. Use it for the
# version-local manual headings rather than a second release constant.
version = text(ROOT / "distribution" / "VERSION").strip()
for content, owner in ((admin, "README.md"), (commands, "COMMANDS.md"),
                       (ui, "UI_CONSOLE.md")):
    if not content.startswith(f"# KANGER {version} — "):
        fail(f"{owner} heading does not match distribution/VERSION ({version})")

# The distribution has exactly three customer manual roles. README is the
# installation/admin entry point; the other two live under docs/.
for marker in (
    "Installation, Update and Administration Manual",
    "docs/COMMANDS.md",
    "docs/UI_CONSOLE.md",
    "/etc/kanger/kanger.conf",
    "/etc/kanger/instance.conf",
    "/var/lib/kanger/KANGER/<user-id>/kanger.conf",
    "RegistrationPolicy.TRUSTED",
    "RegistrationPolicy.EMAIL_VERIFIED",
    "update.sh --force",
):
    require(admin, marker, "README.md")

# Every canonical command syntax registered in the live command metadata must
# be present literally in the command manual. A new registry definition cannot
# silently ship without customer documentation.
registry = text(ROOT / "kanger-command" / "src" / "org" / "kanger" / "command" / "CommandRegistry.java")
syntax_pattern = re.compile(
    r"define(?:WithFamilySpellings)?\(\s*CommandIntent\.[A-Z0-9_]+,\s*\"([^\"]+)\"",
    re.S,
)
syntaxes = []
for match in syntax_pattern.finditer(registry):
    syntax = match.group(1)
    if syntax not in syntaxes:
        syntaxes.append(syntax)
if len(syntaxes) < 30:
    fail(f"only {len(syntaxes)} canonical command syntaxes discovered")
for syntax in syntaxes:
    require(commands, syntax, "docs/COMMANDS.md")

for marker in (
    "Prefix resolution",
    "Confirmation boundary",
    "Canonical `status`",
    "status core transaction",
    "status core levels",
    "status storage",
    "status session",
    "status runtime",
    "unavailable",
    "schema bases",
    "UNQUALIFIED",
    "quiescent",
):
    require_ci(commands, marker, "docs/COMMANDS.md")

# Stage 102 (PR #162): BASE is a compatibility spelling, not a canonical
# operator family. The registry still contains hidden compatibility intents.
developer_console = text(ROOT / "developer-distribution" / "docs" / "CONSOLE.md")
for content, owner in ((commands, "COMMANDS.md"), (developer_console, "CONSOLE.md")):
    if re.search(r"^#{2,6}\s+(?:\d+\.\s+)?BASE(?:\s+statements)?\s*$", content, re.I | re.M):
        fail(f"{owner} promotes compatibility BASE to a canonical heading")
    if not re.search(r"^: rule(?: all| base)?$", content, re.M):
        fail(f"{owner} lacks paired rule command/operator output")

# Render actual standalone Console input, not a generic shell prompt.
# Derive the canonical marker from the terminal boundary and reject old
# presentation-only prompts in fenced text transcripts.
console_input = text(ROOT / "kanger-console" / "src" / "org" / "kanger" / "ConsoleLineInput.java")
prompt = re.search(r'reader\.readLine\("\\n([^"]+)"\)', console_input)
if prompt is None or prompt.group(1) != ": ":
    fail("standalone Console prompt changed; reconcile operator transcripts")
if not developer_console.startswith(f"# KANGER {version} Console"):
    fail("CONSOLE.md heading does not match distribution/VERSION")
prompt_counts = {}
for content, owner in ((commands, "COMMANDS.md"), (ui, "UI_CONSOLE.md"),
                       (developer_console, "CONSOLE.md")):
    transcripts = re.findall(r"^```text[ \t]*\n(.*?)^```[ \t]*$", content, re.M | re.S)
    if any(re.search(r"^> ", block, re.M) for block in transcripts):
        fail(f"{owner} contains a noncanonical Console prompt")
    count = sum(len(re.findall(r"^" + re.escape(prompt.group(1)), block, re.M))
                for block in transcripts)
    if not count:
        fail(f"{owner} lacks canonical Console transcript prompts")
    prompt_counts[owner] = count
print(f"DOCUMENTATION_PASS product_version={version} console_prompts={sum(prompt_counts.values())}")
require(ui, "composes `rule tree <id>`", "UI_CONSOLE.md")
if "composes `base tree" in ui:
    fail("UI manual promotes compatibility base tree to a new UI action")

# Configuration keys are derived from the production template. Numbered CORS
# origins are documented as the supported N-form rather than forcing one prose
# line per example slot.
config = text(ROOT / "kanger-server" / "deploy" / "kanger.conf.example")
keys = set()
for line in config.splitlines():
    match = re.match(r"\s*#?\s*(server\.[A-Za-z0-9_.]+)\s*=", line)
    if not match:
        continue
    key = match.group(1)
    key = re.sub(r"server\.cors\.allowed\.origin\.\d+$",
                 "server.cors.allowed.origin.N", key)
    keys.add(key)
if len(keys) < 20:
    fail(f"only {len(keys)} production configuration keys discovered")
for key in sorted(keys):
    require(admin, key, "README.md")

# TECH structure/labels are derived from the Browser source. Presentation-local
# and canonical STATUS projections must remain described in the UI manual.
presentation = text(ROOT / "html" / "presentation.js")
tech_status = text(ROOT / "html" / "tech-status.js")
local_sections = re.findall(r"createTechSection\(body,\s*'([^']+)'", presentation)
canonical_sections = re.findall(r"createSection\(body,\s*'([^']+)'", tech_status)
metric_labels = re.findall(r"\blabel:\s*'([^']+)'", tech_status)
for label in local_sections + canonical_sections + metric_labels:
    require_ci(ui, label, "docs/UI_CONSOLE.md")

for marker in (
    "25vw",
    "parent-owned",
    "structured read",
    "no periodic polling",
    "Browser Generation vs Storage generation",
    "Canonical STATUS",
    "Operation = idle",
    "10 bases",
):
    require_ci(ui, marker, "docs/UI_CONSOLE.md")

print(f"DOCUMENTATION_PASS manuals=3 canonical_syntaxes={len(syntaxes)} config_keys={len(keys)}")
print(f"DOCUMENTATION_PASS tech_sections={len(local_sections) + len(canonical_sections)} tech_labels={len(metric_labels)}")
print("DOCUMENTATION_OK")
