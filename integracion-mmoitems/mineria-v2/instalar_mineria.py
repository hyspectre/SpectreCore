#!/usr/bin/env python3
"""Hydev Miner integration installer: edits only whitelisted MMOItems IDs.

Requires Python 3 and PyYAML for strict validation before any write.
Dry run by default. --aplicar creates backups, preserves unrelated lines,
and atomically updates the original MMOItems type and station YAML files.
"""
from __future__ import annotations
import argparse
import datetime
import os
from pathlib import Path
import re
import shutil
import sys
import tempfile
import yaml

ROOT = Path(__file__).resolve().parent
TYPES = {
    "MATERIAL": ROOT / "MATERIAL_MINERIA_NUEVOS.yml",
    "GEM_STONE": ROOT / "GEM_STONE_MINERIA_NUEVOS.yml",
    "RELIQUIA": ROOT / "RELIQUIA_MINERIA.yml",
    "TOOL": ROOT / "TOOL_MINERIA_NUEVOS.yml",
}
RECIPE_SOURCE = ROOT / "RECETAS_FORJA_MINERIA.yml"
LOST_SOURCE = ROOT / "RECETA_PICO_PERDIDO_REEMPLAZO.yml"
TOP_ITEM = re.compile(r"""^("[A-Z][A-Z0-9_]*"|'[A-Z][A-Z0-9_]*'|[A-Z][A-Z0-9_]*):[ 	]*(?:#.*)?$""")
TOP_RECIPE = re.compile(r"""^  ("[a-z0-9-]+"|'[a-z0-9-]+'|[a-z0-9-]+):[ 	]*(?:#.*)?$""")
ROOT_KEY = re.compile(r"^[^ 	#][^:\n]*:[ 	]*(?:#.*)?$")

class StrictLoader(yaml.SafeLoader):
    def construct_mapping(self, node, deep=False):
        self.flatten_mapping(node)
        result = {}
        for key_node, value_node in node.value:
            key = self.construct_object(key_node, deep=deep)
            if not isinstance(key, (str, int, float, bool)) or key in result:
                raise ValueError(f"Clave YAML duplicada o no admitida: {key!r}")
            result[key] = self.construct_object(value_node, deep=deep)
        return result

def strict_yaml(text):
    try:
        value = yaml.load(text, Loader=StrictLoader)
    except yaml.YAMLError as error:
        raise ValueError(f"YAML inválido: {error}") from error
    if value is None and not any(x.strip() and not x.lstrip().startswith("#") for x in text.splitlines()):
        return {}
    if not isinstance(value, dict):
        raise ValueError("Se esperaba un mapa YAML")
    return value

def overlay(old, new):
    if not isinstance(old, dict) or not isinstance(new, dict):
        return new
    return {**old, **{k: overlay(old.get(k), v) for k, v in new.items()}}

def lines_and_sections(text: str, matcher: re.Pattern, stop_at_root=False):
    lines = text.splitlines(keepends=True)
    spans = {}
    positions = [(i, m.group(1).strip(chr(34) + chr(39))) for i, line in enumerate(lines)
                 if (m := matcher.fullmatch(line.rstrip("\r\n")))]
    if len({name for _, name in positions}) != len(positions):
        raise ValueError("IDs duplicados en archivo de origen o destino")
    for n, (start, key) in enumerate(positions):
        end = positions[n + 1][0] if n + 1 < len(positions) else len(lines)
        if stop_at_root:
            for i in range(start + 1, end):
                if ROOT_KEY.fullmatch(lines[i].rstrip("\r\n")):
                    end = i
                    break
        spans[key] = (start, end)
    return lines, spans

def merge_items(original: str, incoming: str, label: str, *, only_missing=False):
    old_lines, old_spans = lines_and_sections(original, TOP_ITEM)
    source_lines, new_spans = lines_and_sections(incoming, TOP_ITEM)
    old_data, new_data = strict_yaml(original), strict_yaml(incoming)
    if set(old_spans) != set(old_data) or set(new_spans) != set(new_data):
        raise ValueError(f"{label}: formato de IDs no admitido; no se modifica")
    if not new_spans:
        raise ValueError(f"{label}: no se encontraron entradas MMOItems")
    updates = {}
    additions = []
    for key, (start, end) in new_spans.items():
        block = "".join(source_lines[start:end]).rstrip() + "\n"
        if key in old_spans:
            if only_missing:
                continue
            a, b = old_spans[key]
            previous = "".join(old_lines[a:b]).rstrip() + "\n"
            combined = overlay(old_data[key], new_data[key])
            if combined != old_data[key]:
                updates[key] = (block if combined == new_data[key] else
                                yaml.safe_dump({key: combined}, allow_unicode=True, sort_keys=False))
        else:
            additions.append(block)
    merged = old_lines[:]
    for key, (start, end) in sorted(
            ((k, old_spans[k]) for k in updates), key=lambda x: x[1][0],
            reverse=True):
        merged[start:end] = [updates[key]]
    result = "".join(merged).rstrip() + "\n"
    if additions:
        result += "\n".join(additions)
    if strict_yaml(result) != {**old_data, **{k: (old_data[k] if only_missing and k in old_data else
                                                   overlay(old_data.get(k), v)) for k, v in new_data.items()}}:
        raise ValueError(f"{label}: la fusión no conserva los datos esperados")
    return result, sorted(updates), sorted(new_spans.keys() - old_spans.keys())

def patch_permission(text: str, name: str, permission: str) -> tuple[str, bool]:
    lines, spans = lines_and_sections(text, TOP_ITEM)
    if name not in spans:
        print(f"ADVERTENCIA: objeto original {name} no encontrado: verificarlo en el servidor.")
        return text, False
    a, b = spans[name]
    fragment = "".join(lines[a:b])
    legacy = re.search(r"(?m)^    item-permissions:", fragment)
    if legacy:
        if re.search(r"(?m)^    permission:", fragment):
            # Consolidate both lists without dropping a pre-existing requirement.
            part = fragment[legacy.start():].splitlines(keepends=True)
            count = 1
            while count < len(part) and re.match(r"^ {4,}-\s", part[count]):
                count += 1
            raw = part[0].partition(":")[2].partition("#")[0].strip()
            if raw and not (raw.startswith("[") and raw.endswith("]")):
                raise ValueError(f"{name}: lista de permisos antiguos no reconocida")
            nodes = raw[1:-1].split(",") if raw else [x.strip()[1:] for x in part[1:count]]
            end = legacy.start() + sum(map(len, part[:count]))
            # Refuse ambiguous list continuations instead of overwriting other data.
            tail = fragment[end:]
            meaningful = next((x for x in tail.splitlines() if x.strip() and not x.lstrip().startswith("#")), "")
            if re.match(r"^ {4,}-\s", meaningful):
                raise ValueError(f"{name}: revisar la lista de permisos antiguos")
            lines[a:b] = [fragment[:legacy.start()] + tail]
            merged = "".join(lines)
            for node in nodes:
                node = node.partition("#")[0].strip().strip("\"'")
                if node:
                    if not re.fullmatch(r"[\w.*-]+", node):
                        raise ValueError(f"{name}: permiso antiguo no reconocido")
                    merged, _ = patch_permission(merged, name, node)
            return patch_permission(merged, name, permission)[0], True
        lines[a:b] = [fragment[:legacy.start()] + fragment[legacy.start():].replace("item-permissions:", "permission:", 1)]
        return patch_permission("".join(lines), name, permission)[0], True
    entries = fragment.splitlines(keepends=True)
    start = next((i for i, line in enumerate(entries)
                 if re.match(r"^  base:\s*$", line)), None)
    if start is None:
        raise ValueError(f"{name}: entrada sin base; no se modifica")
    existing = next((i for i in range(start + 1, len(entries))
                     if re.match(r"^    permission:", entries[i])), None)
    if existing is not None:
        line = entries[existing].rstrip("\r\n")
        header, _, comment = line.partition("#")
        value = header.split(":", 1)[1].strip()
        if value:
            if not re.fullmatch(r"\[\s*(?:[\w.'\x22*-]+(?:\s*,\s*[\w.'\x22*-]+)*)?\s*\]", value):
                raise ValueError(f"{name}: formato de permission no reconocido")
            permissions = [entry.strip().strip("'\x22") for entry in value[1:-1].split(",")]
            if permission in permissions:
                return text, False
            separator = ", " if value[1:-1].strip() else ""
            entries[existing] = "    permission: " + value[:-1] + separator + permission + "]" + (" #" + comment if comment else "") + "\n"
        else:
            index = existing + 1
            indent = "    "
            for entry in entries[index:]:
                if not entry.strip() or entry.lstrip().startswith("#"):
                    continue
                match = re.match(r"^( {4,})-\s+(.*)", entry)
                if not match:
                    break
                indent = match[1]
                if match[2].split("#", 1)[0].strip().strip("'\x22") == permission:
                    return text, False
            entries.insert(index, f"{indent}- {permission}\n")
    else:
        entries.insert(start + 1, f"    permission:\n    - {permission}\n")
    lines[a:b] = ["".join(entries)]
    return "".join(lines), True

def replace_base_field(text, item, field, replacement):
    lines, spans = lines_and_sections(text, TOP_ITEM)
    if item not in spans:
        return text
    start, end = spans[item]
    base = next(i for i in range(start, end) if lines[i].strip() == "base:")
    index = next((i for i in range(base + 1, end) if lines[i].startswith("    " + field + ":")), None)
    if index is None:
        lines.insert(base + 1, replacement)
    else:
        stop = index + 1
        while stop < end and re.match(r"^ {4,}- ", lines[stop]):
            stop += 1
        lines[index:stop] = [replacement]
    return "".join(lines)

def repair_gem_lore(text, source):
    rows, gems = lines_and_sections(source, TOP_ITEM)
    for item, (start, end) in gems.items():
        lore = next(i for i in range(start, end) if rows[i].startswith("    lore:"))
        last = lore + 1
        while last < end and rows[last].startswith("    -"):
            last += 1
        text = replace_base_field(text, item, "lore", "".join(rows[lore:last]))
        text = replace_base_field(text, item, "lore-format", "    lore-format: gema-minera\n")
    return text

def make_unbreakable(text: str, item: str) -> str:
    lines, spans = lines_and_sections(text, TOP_ITEM)
    if item not in spans:
        return text
    start, end = spans[item]
    for i in range(start + 1, end):
        if re.match(r"^    unbreakable:", lines[i]):
            lines[i] = re.sub(r"(?<=unbreakable:)[^#\r\n]*", " true ", lines[i]).rstrip() + "\n"
            return "".join(lines)
    for i in range(start + 1, end):
        if re.match(r"^  base:\s*(?:#.*)?$", lines[i]):
            lines.insert(i + 1, "    unbreakable: true\n")
            return "".join(lines)
    raise ValueError(f"{item}: entrada sin base")

def recipe_area(text: str):
    data = strict_yaml(text)
    if not isinstance(data.get("recipes"), dict):
        raise ValueError("La Forja no contiene un mapa de recetas")
    rows = text.splitlines(keepends=True)
    roots = [i for i, line in enumerate(rows)
             if ROOT_KEY.fullmatch(line.rstrip("\r\n"))]
    begin = next((i for i in roots if rows[i].split("#", 1)[0].strip().rstrip(":").strip(chr(34) + chr(39)) == "recipes"), None)
    if begin is None:
        raise ValueError("La Forja no contiene sección recipes:")
    end = next((i for i in roots if i > begin), len(rows))
    return rows, begin, end

def read_recipes(source: Path):
    rows, start, end = recipe_area(source.read_text(encoding="utf-8"))
    local = "".join(rows[start + 1:end])
    content, spans = lines_and_sections(local, TOP_RECIPE)
    if not spans or set(spans) != set(strict_yaml(source.read_text(encoding="utf-8"))["recipes"]):
        raise ValueError(f"Recetas ausentes o formato no admitido: {source.name}")
    return {name: "".join(content[a:b]).rstrip() + "\n"
            for name, (a,b) in spans.items()}

# Previous shipped recipe bodies identify untouched recipes on existing installations.
RETIRED_RECIPES = '''  lingote-mitrilo:
    output: 'mmoitems{type=MATERIAL,id=LINGOTE_MITRILO}'
    crafting-time: 5
    conditions:
    - 'permission{list="hydev.mineria.mitrilo";display="Minería nivel 18"}'
    ingredients:
    - 'mmoitem{type=MATERIAL,id=MITRILO,amount=2}'

  cristal-mitrilo:
    output: 'mmoitems{type=MATERIAL,id=CRISTAL_MITRILO}'
    crafting-time: 5
    conditions:
    - 'permission{list="hydev.mineria.mitrilo";display="Minería nivel 18"}'
    ingredients:
    - 'mmoitem{type=MATERIAL,id=LINGOTE_MITRILO,amount=2}'
    - 'vanilla{type=AMETHYST_SHARD,amount=4}'

'''

def retire_lantern_recipes(original: str) -> str:
    """Remove the two previous forge offers, not any owned items or custom recipes."""
    if not re.search(r"(?m)^  [\"']?(?:brujula-geologica|farol-mitrilo)[\"']?:", original):
        return original
    rows, start, end = recipe_area(original)
    lines, spans = lines_and_sections("".join(rows[start+1:end]), TOP_RECIPE)
    data = strict_yaml(original)
    expected = {"brujula-geologica": "mmoitems{type=TOOL,id=BRUJULA_GEOLOGICA}",
                "farol-mitrilo": "mmoitems{type=TOOL,id=FAROL_MITRILO}"}
    removed = {key for key, output in expected.items() if key in spans
               and data["recipes"][key].get("output") == output}
    for a, b in sorted((spans[key] for key in removed), reverse=True):
        del lines[a:b]
    if not removed:
        return original
    # Preserve a valid empty recipe map when a station only had retired offers.
    if set(data["recipes"]) == removed:
        rows[start:end] = ["recipes: {}\n"]
    else:
        rows[start+1:end] = lines
    result = "".join(rows)
    for key in removed:
        del data["recipes"][key]
    if strict_yaml(result) != data:
        raise ValueError("Retiro de recetas: se alteraría una receta ajena")
    return result

def merge_recipes(original: str, additions: dict, lost: dict):
    rows, start, end = recipe_area(original)
    old_lines = rows[start + 1:end]
    old_text = "".join(old_lines)
    lines, spans = lines_and_sections(old_text, TOP_RECIPE, stop_at_root=True)
    if set(spans) != set(strict_yaml(original)["recipes"]):
        raise ValueError("Formato de IDs de recetas no admitido")
    to_add = []
    to_replace = {}
    obsolete, old_spans = lines_and_sections(RETIRED_RECIPES, TOP_RECIPE)
    for key, (start_old, end_old) in old_spans.items():
        if key in spans:
            first, last = spans[key]
            if "".join(lines[first:last]).strip() == "".join(obsolete[start_old:end_old]).strip():
                to_replace[key] = ""
    for key, block in {**additions, **lost}.items():
        if key in spans:
            a, b = spans[key]
            current = "".join(lines[a:b]).rstrip() + "\n"
            if current != block:
                to_replace[key] = block
        else:
            to_add.append(block)
    result = lines[:]
    for key, (a,b) in sorted(((key, spans[key]) for key in to_replace),
                              key=lambda x: x[1][0], reverse=True):
        result[a:b] = [to_replace[key]]
    result_text = "".join(result).rstrip() + "\n"
    if to_add:
        result_text += "\n".join(to_add)
    rows[start + 1:end] = [result_text]
    return "".join(rows), sorted(to_replace), sorted((set(additions) | set(lost)) - set(spans))

def repair_recipe_view(station: str, template: str) -> str:
    """Repair the missing MMOItems upgrade view without replacing custom layouts."""
    installed = strict_yaml(station)
    keys = ("gui-layout", "items", "recipe")
    recipe = installed
    for key in keys:
        if not isinstance(recipe, dict) or key not in recipe:
            return station
        recipe = recipe[key]
    if not isinstance(recipe, dict) or "upgrade" in recipe:
        return station
    default = strict_yaml(template)["gui-layout"]["items"]["recipe"]["upgrade"]

    # Locate the node with YAML's parser rather than matching similarly named
    # sections in recipes, preview inventories or comments.
    node = yaml.compose(station, Loader=yaml.SafeLoader)
    for key in keys:
        node = next(value for name, value in node.value if name.value == key)
    if node.flow_style:
        replacement = yaml.safe_dump({**recipe, "upgrade": default}, allow_unicode=True,
                                     default_flow_style=True, sort_keys=False, width=1000000).strip()
        repaired = station[:node.start_mark.index] + replacement + station[node.end_mark.index:]
    else:
        indent = node.start_mark.column
        start = node.start_mark.index - indent
        block = yaml.safe_dump({"upgrade": default}, allow_unicode=True, sort_keys=False)
        if station[start:node.start_mark.index] != " " * indent:
            raise ValueError("Forja Minera: formato de la vista de recetas no admitido")
        insertion = "".join(" " * indent + line + "\n" for line in block.splitlines())
        repaired = station[:start] + insertion + station[start:]
    recipe["upgrade"] = default
    if strict_yaml(repaired) != installed:
        raise ValueError("Forja Minera: la reparación alteraría la configuración existente")
    return repaired

def detect_forge(plugin: Path, requested: str | None):
    if requested:
        target = Path(requested).expanduser().resolve()
        if not target.is_file():
            raise ValueError(f"Forja inexistente: {target}")
        return target
    location = plugin / "crafting-stations"
    candidates = []
    if location.is_dir():
        for path in location.glob("*.yml"):
            if path.name != "forja-minera.yml" and re.search(r"(?m)^  picoperdido:[ \t]*(?:#.*)?$", path.read_text(encoding="utf-8")):
                candidates.append(path)
    if not candidates:
        return None
    if len(candidates) != 1:
        raise ValueError(f"No se identificó una Forja única ({len(candidates)} coincidencias); "
                         "indica --forja <archivo.yml>.")
    return candidates[0]

# Exact previously shipped sections; only remove our own unmodified text.
PREVIOUS_TOOL_LORE = {
    "TALADRO": [
        "&f  <gradient:#74B8B5:#D0B8E9>ᴇsᴛᴀᴅísᴛɪᴄᴀs</gradient>",
        "&7 Minería: &fBloques de roca",
        "&7 Intervalo: &f0,50 s",
        "&7 Rocas adicionales: &f0",
    ],
    "PICO_GEMAS": [
        "&f  <gradient:#74B8B5:#D0B8E9>ᴇsᴛᴀᴅísᴛɪᴄᴀs</gradient>",
        "&7 Resonancia máxima: &f50",
        "&7 Ventana de activación: &f30 s",
        "&7 Carga por mena: &f1 / 2 / 4",
    ],
}

def refresh_tool_lore(current: list[str], wanted: list[str], previous: list[str]) -> list[str]:
    # Preserve the original item lore, replacing the exact old managed section.
    def find_block(block):
        return next((i for i in range(len(current) - len(block) + 1)
                     if current[i:i+len(block)] == block), None)

    if find_block(wanted) is not None:
        return current
    index = find_block(previous)
    if index is not None:
        return current[:index] + wanted + current[index+len(previous):]
    return current + wanted

def prepare_tool_definitions(original: str, incoming: str, legacy: str) -> str:
    """Minimum real sockets of color '1', preserving existing colors and custom original lore."""
    existing, definitions, patches = strict_yaml(original), strict_yaml(incoming), strict_yaml(legacy)
    for item, patch in patches.items():
        if item not in existing:
            continue  # Never create incomplete legacy items.
        previous = existing[item]["base"]
        current_lore = previous.get("lore", [])
        if not isinstance(current_lore, list) or not all(isinstance(line, str) for line in current_lore):
            raise ValueError(f"{item}: revisar el lore original")
        wanted = patch["base"]["lore"]
        lore = refresh_tool_lore(current_lore, wanted, PREVIOUS_TOOL_LORE[item])
        definitions[item] = {"base": {**patch["base"], "lore": lore}}
    for item, definition in definitions.items():
        prior = existing.get(item, {}).get("base", {})
        base = definition["base"]
        old_slots = prior.get("gem-sockets", [])
        if old_slots is None:
            old_slots = []
        if not isinstance(old_slots, list) or not all(
                isinstance(slot, str) or type(slot) is int for slot in old_slots):
            raise ValueError(f"{item}: las ranuras deben ser una lista de colores")
        # Numeric 1 in older YAML means the exact string color "1" in MMOItems.
        old_slots = [str(slot) for slot in old_slots]
        count = base["gem-sockets"].count("1")
        base["gem-sockets"] = old_slots + ["1"] * max(0, count - old_slots.count("1"))
        # Never downgrade a customized revision; advance only when actual content changes.
        old_revision = prior.get("revision-id", 0)
        if type(old_revision) not in (int, float) or old_revision < 0 or int(old_revision) != old_revision:
            raise ValueError(f"{item}: revisar revision-id")
        old_revision = int(old_revision)
        previous_revision = base.pop("revision-id")
        changed = any(prior.get(key) != value for key, value in base.items())
        base["revision-id"] = max(previous_revision, old_revision + int(changed))
    return yaml.safe_dump(definitions, allow_unicode=True, sort_keys=False, width=1000000)

def gem_output(recipe):
    """Recognize actual GEM_STONE output, not a gem consumed by other recipes."""
    if not isinstance(recipe, dict):
        return None
    output = recipe.get("output")
    if not isinstance(output, str) or not re.fullmatch(r"mmoitems\{[^{}]+\}", output.strip(), re.I):
        return None
    fields = dict((k.lower(), v.strip().strip("\"'")) for k, v in
                  re.findall(r"([a-zA-Z-]+)\s*=\s*([^,;}]+)", output))
    if fields.get("type", "").upper() != "GEM_STONE":
        return None
    return fields.get("id", "").upper() or None

def replace_recipe_map(text, recipes):
    """Replace only recipes, retaining GUI, command and station settings byte-for-byte."""
    data = strict_yaml(text)
    if data.get("recipes") == recipes:
        return text
    node = yaml.compose(text, Loader=yaml.SafeLoader)
    entries = node.value
    index = next((i for i,(key,_) in enumerate(entries) if key.value == "recipes"), None)
    if index is None:
        raise ValueError("Estación sin sección recipes")
    key, _ = entries[index]
    if key.start_mark.column != 0:
        raise ValueError("Formato de estación no admitido")
    lines = text.splitlines(keepends=True)
    first = key.start_mark.line
    last = entries[index+1][0].start_mark.line if index+1<len(entries) else len(lines)
    block = yaml.safe_dump({"recipes": recipes}, allow_unicode=True, sort_keys=False, width=180)
    result = "".join(lines[:first]) + block + "".join(lines[last:])
    data["recipes"] = recipes
    if strict_yaml(result) != data:
        raise ValueError("Forja de Gemas: se alteraría configuración ajena")
    return result

def plan_gem_forge(plugin, changes, external_forge=None):
    """Transfer installed recipes verbatim by content; never overwrite customized costs."""
    target = plugin / "crafting-stations" / "forja-gemas.yml"
    template = (ROOT / "forja-gemas.yml").read_text(encoding="utf-8")
    default = strict_yaml(template)["recipes"]
    existing = target.read_text(encoding="utf-8") if target.exists() else template
    chosen = dict(strict_yaml(existing)["recipes"]) if target.exists() else {}
    def append(key, definition):
        if any(definition == previous for previous in chosen.values()):
            return
        unique = key
        n = 2
        while unique in chosen:
            unique = f"{key}-traslado-{n}"
            n += 1
        chosen[unique] = definition

    paths = set((plugin / "crafting-stations").glob("*.yml"))
    paths.update(path for path in changes if path.parent == target.parent)
    if external_forge is not None:
        paths.add(external_forge)
    for path in sorted(paths):
        if path == target:
            continue
        text = changes.get(path)
        if text is None:
            text = path.read_text(encoding="utf-8")
        if "GEM_STONE" not in text.upper():
            continue
        recipes = strict_yaml(text).get("recipes")
        if not isinstance(recipes, dict):
            continue
        moved = {key: value for key, value in recipes.items() if gem_output(value)}
        if not moved:
            continue
        for key, value in moved.items():
            append(str(key), value)
        changes[path] = replace_recipe_map(text, {key:value for key,value in recipes.items() if key not in moved})
        print(f"Forja de Gemas: {len(moved)} recetas trasladadas desde {path.name}")
    for key, value in default.items():
        if not any(gem_output(other) == gem_output(value) for other in chosen.values()):
            append(key, value)
    # Keep the shipped combat/mining/arcane grouping on a newly installed forge.
    if not target.exists():
        ordered = {}
        for value in default.values():
            ordered.update((k, v) for k,v in chosen.items() if gem_output(v) == gem_output(value))
        ordered.update(chosen)
        chosen = ordered
    changes[target] = repair_recipe_view(replace_recipe_map(existing, chosen), template)

def install_gem_forge(plugin, apply):
    """Focused update: existing gem templates/stats and non-gem recipes remain intact."""
    changes = {}
    matches = [p for p in (plugin / "item").glob("*.yml") if p.stem.upper() == "GEM_STONE"]
    if len(matches) != 1:
        raise ValueError("No se encontró un único catálogo GEM_STONE.yml")
    dest = matches[0]
    contents = dest.read_text(encoding="utf-8")
    for name in ("GEM_STONE_MINERIA_NUEVOS.yml", "GEM_STONE_RAMAS_MINERAS.yml", "GEM_STONE_AMATISTA.yml"):
        contents, _, added = merge_items(contents, (ROOT/name).read_text(encoding="utf-8"), "GEM_STONE", only_missing=True)
        if added:
            print(f"Gemas faltantes: {', '.join(added)}")
    changes[dest] = contents
    fmt = plugin / "language/lore-formats/gema-minera.yml"
    if not fmt.exists():
        changes[fmt] = (ROOT / "gema-minera.yml").read_text(encoding="utf-8")
    material_files = [p for p in (plugin/"item").glob("*.yml") if p.stem.upper() == "MATERIAL"]
    if len(material_files) != 1:
        raise ValueError("No se encontró un único catálogo MATERIAL.yml")
    available = strict_yaml(material_files[0].read_text(encoding="utf-8"))
    missing = {"PALADIO", "MITRILO", "AMATISTA_RESONANTE"} - available.keys()
    if missing:
        raise ValueError(f"Faltan materiales: {', '.join(sorted(missing))}. Instala los materiales mineros primero.")
    plan_gem_forge(plugin, changes)
    save_changes(plugin, changes, apply)

def install(plugin: Path, forge: Path, apply: bool):
    changes: dict[Path, str] = {}
    for typ, src in TYPES.items():
        matches = [p for p in (plugin / "item").glob("*.yml") if p.stem.upper() == typ]
        if len(matches) > 1:
            raise ValueError(f"Hay varios archivos para {typ}: {matches}")
        dest = matches[0] if matches else plugin / "item" / f"{typ.lower()}.yml"
        if not dest.is_file() and typ != "RELIQUIA":
            raise ValueError(f"Falta el tipo original {dest}; no se creará otro tipo.")
        old = dest.read_text(encoding="utf-8") if dest.exists() else ""
        incoming = src.read_text(encoding="utf-8")
        if typ == "TOOL":
            incoming = prepare_tool_definitions(old, incoming,
                (ROOT / "TOOL_EXISTENTES_PRESENTACION.yml").read_text(encoding="utf-8"))
        new, replaced, added = merge_items(old, incoming, typ,
                                          only_missing=(typ == "GEM_STONE"))
        if typ == "TOOL":
            # PyYAML emits the requested block list; normalize an equivalent old inline
            # list too (merge_items otherwise keeps semantically unchanged YAML).
            for item, definition in strict_yaml(incoming).items():
                rows, spans = lines_and_sections(new, TOP_ITEM)
                start, end = spans[item]
                if any(re.match(r"^    gem-sockets: *\[", row) for row in rows[start:end]):
                    slots = definition["base"]["gem-sockets"]
                    replacement = "".join("    " + row + "\n" for row in
                                          yaml.safe_dump({"gem-sockets": slots},
                                                         default_flow_style=False).splitlines())
                    normalized = replace_base_field(new, item, "gem-sockets", replacement)
                    if strict_yaml(normalized) != strict_yaml(new):
                        raise ValueError(f"{item}: no se pudo normalizar la lista de ranuras")
                    new = normalized
        if typ == "GEM_STONE":
            new = repair_gem_lore(new, src.read_text(encoding="utf-8"))
            branches = (ROOT / "GEM_STONE_RAMAS_MINERAS.yml").read_text(encoding="utf-8")
            new, changed_branches, added_branches = merge_items(new, branches, typ)
            replaced.extend(changed_branches)
            added.extend(added_branches)
            new, _, added_amethyst = merge_items(new, (ROOT/"GEM_STONE_AMATISTA.yml").read_text(encoding="utf-8"),
                                                  typ, only_missing=True)
            added.extend(added_amethyst)
        for item, permission in (
                ([("COMPACTADOR", "hydev.mineria.hechizados")]
                 if typ == "MATERIAL" else
                 [("TALADRO","hydev.mineria.paladio"),
                  ("PICO_GEMAS","hydev.mineria.resonancia")]
                 if typ == "TOOL" else [])):
            new, _ = patch_permission(new, item, permission)
            if typ == "TOOL":
                new = make_unbreakable(new, item)
        changes[dest] = new
        print(f"{typ}: nuevos {len(added)}, actualizados {len(replaced)}; "
              f"objetos originales preservados")
    dedicated = plugin / "crafting-stations" / "forja-minera.yml"
    template = (ROOT / "forja-minera.yml").read_text(encoding="utf-8")
    station = template
    if forge and forge != dedicated:
        for block in read_recipes(forge).values():
            for item, key in (("TALADRO", "guante-minero"), ("COMPACTADOR", "compactador")):
                if re.search(r"^    output:.*\bid=" + item + r"[,;}]", block, re.M):
                    body = re.sub(r"^  [a-z0-9-]+:", "  " + key + ":", block, count=1)
                    station = merge_recipes(station, {key: body}, {})[0]
    if dedicated.exists():
        # Preserve server-specific recipes and GUI options on later installs.
        rows, begin, end = recipe_area(station)
        recipe_rows, spans = lines_and_sections("".join(rows[begin+1:end]), TOP_RECIPE)
        managed = {key: "".join(recipe_rows[a:b]) for key,(a,b) in spans.items()}
        station = merge_recipes(dedicated.read_text(encoding="utf-8"), managed, {})[0]
        station = retire_lantern_recipes(station)
    changes[dedicated] = repair_recipe_view(station, template)
    for path in (plugin / "crafting-stations").glob("*.yml"):
        if path == dedicated:
            continue
        original = path.read_text(encoding="utf-8")
        retired = retire_lantern_recipes(original)
        if retired != original:
            changes[path] = retired
    plan_gem_forge(plugin, changes, forge)
    for fmt in ("gema-minera", "reliquia-compacta", "herramienta-minera"):
        target = plugin / "language/lore-formats" / (fmt + ".yml")
        if fmt in ("gema-minera", "herramienta-minera") or not target.exists():
            changes[target] = (ROOT / (fmt + ".yml")).read_text(encoding="utf-8")
    save_changes(plugin, changes, apply)

def save_changes(plugin, changes, apply):
    for path, new in changes.items():
        if path.exists():
            strict_yaml(path.read_text(encoding="utf-8"))
        strict_yaml(new)
    modified = {path: new for path, new in changes.items()
                if not path.exists() or path.read_text(encoding="utf-8") != new}
    if not modified:
        print("Todos los archivos ya están actualizados.")
        return
    for path in modified:
        print("  " + ("ACTUALIZAR" if apply else "SIMULAR") + " " + str(path))
    if not apply:
        print("Simulación completa. Vuelve a ejecutar con --aplicar para realizar copias de seguridad y guardar.")
        return
    name = datetime.datetime.now().strftime("mineria_%Y%m%d_%H%M%S_%f")
    backup = plugin / ".hydev-backups" / name
    backup.mkdir(parents=True, exist_ok=False)
    for path in modified:
        # Preserve relative paths, including custom forja path when external.
        if path.is_relative_to(plugin):
            relative = path.relative_to(plugin)
        else:
            relative = Path("forja_externa") / path.name
        destination = backup / relative
        destination.parent.mkdir(parents=True, exist_ok=True)
        if path.exists():
            shutil.copy2(path, destination)
    completed = []
    try:
        for path, data in modified.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", newline="\n",
                                              dir=path.parent, prefix=".hydev-", suffix=".tmp",
                                              delete=False) as tmp:
                tmp.write(data)
                temporary = Path(tmp.name)
            try:
                os.replace(temporary, path)
                completed.append(path)
            finally:
                temporary.unlink(missing_ok=True)
    except OSError:
        for path in completed:
            relative = path.relative_to(plugin) if path.is_relative_to(plugin) \
                else Path("forja_externa") / path.name
            if (backup / relative).exists():
                shutil.copy2(backup / relative, path)
            else:
                path.unlink(missing_ok=True)
        raise
    print(f"Instalación completada. Respaldo íntegro: {backup}")
    print("Reinicia MMOItems y verifica las recetas y permisos con un jugador de prueba.")

def main():
    parser=argparse.ArgumentParser(description="Integración segura de Minería Hydev en MMOItems")
    parser.add_argument("plugin",help="Ruta a plugins/MMOItems del servidor")
    parser.add_argument("--forja",help="Ruta al YAML de la Forja original (si no contiene picoperdido)")
    parser.add_argument("--aplicar",action="store_true",help="Aplicar cambios con respaldo")
    parser.add_argument("--solo-gemas",action="store_true",help="Instalar solo Forja de Gemas, trasladar recetas y completar gemas faltantes")
    args=parser.parse_args()
    plugin=Path(args.plugin).expanduser().resolve()
    if not (plugin / "item").is_dir():
        parser.error("No existe plugins/MMOItems/item")
    try:
        if args.solo_gemas:
            install_gem_forge(plugin,args.aplicar)
        else:
            install(plugin,detect_forge(plugin,args.forja),args.aplicar)
    except (ValueError,OSError,UnicodeError) as error:
        print(f"Error: {error}",file=sys.stderr)
        sys.exit(2)

if __name__=="__main__":
    main()
