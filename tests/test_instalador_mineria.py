"""Integration smoke tests: real rewards, behavior, safe MMOItems installer."""
import importlib.util
import tempfile
from pathlib import Path
import yaml

root=Path(__file__).resolve().parents[1]
pack=root/"integracion-mmoitems/mineria-v2"
source=pack/"instalar_mineria.py"
spec=importlib.util.spec_from_file_location("hydev_mineria_installer",source)
module=importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
perms=yaml.safe_load((root/"integracion-auraskills/rewards/mining.yml").read_text("utf-8"))
assert perms["patterns"][0]["stat"]=="toughness"
assert perms["patterns"][1]["stat"]=="luck"
grants={level:entry[0]["permission"] for level,entry in perms["levels"].items() if entry[0]["type"] == "permission"}
expected={1:"inicial",3:"hechizados",6:"paladio",12:"duendes",15:"resonancia",
          18:"mitrilo",22:"arcana",25:"ingenieria"}
assert grants=={n:"hydev.mineria."+s for n,s in expected.items()}
assert all(p[0]["menu_message"].strip() and p[0]["chat_message"].strip()
           for p in perms["levels"].values())
assert 30 not in perms["levels"] and "tesoromineria1" not in str(perms)
mobs=yaml.safe_load((root/"integracion-mythicmobs/HYDEV_MINERIA.yml").read_text("utf-8"))
skills=yaml.safe_load((root/"integracion-mythicmobs/HYDEV_MINERIA_SKILLS.yml").read_text("utf-8"))
assert len(mobs)==3 and len(skills)==10
for mob in mobs.values():
    assert mob["Options"]["NoAI"] is False
    assert "meleeattack" in mob["AIGoalSelectors"]
    assert "players" in mob["AITargetSelectors"]
    for line in mob["Skills"]:
        identifier=line.split("{s=")[1].split("}")[0]
        assert identifier in skills,identifier

with tempfile.TemporaryDirectory() as tmp:
    plugin=Path(tmp)/"plugins"/"MMOItems"
    (plugin/"item").mkdir(parents=True)
    (plugin/"crafting-stations").mkdir()
    (plugin/"item/MATERIAL.yml").write_text("""# Materiales de Hydev
PALADIO:
  base:
    name: 'Paladio original'
    material: IRON_INGOT
COMPACTADOR:
  base:
    name: 'Compactador original'
    material: IRON_NUGGET
OTHER:
  base:
    material: STONE
""",encoding="utf-8")
    (plugin/"item/TOOL.yml").write_text("""TALADRO:
  base:
    material: STONE_PICKAXE
    name: 'Taladro original'
PICO_GEMAS:
  base:
    material: DIAMOND_PICKAXE
    name: 'Pico Perdido original'
""",encoding="utf-8")
    (plugin/"item/GEM_STONE.yml").write_text("""GEMA_RUBI_1:
  base:
    material: PAPER
    name: Rubí personalizado
GEMA_ANTIGUA:
  base:
    material: AMETHYST_SHARD
""",encoding="utf-8")
    station=plugin/"crafting-stations/forja.yml"
    station.write_text("""recipes:
  picoperdido:
    output: 'mmoitems{type=TOOL,id=PICO_GEMAS}'
    crafting-time: 10
    ingredients:
    - 'vanilla{type=IRON_INGOT,amount=1}'
  otro-original:
    output: 'vanilla{type=IRON_PICKAXE}'
gui-layout:
  name: 'Forja Original'
  slots: 54
""",encoding="utf-8")
    station.write_text(station.read_text().replace("  otro-original:",module.RETIRED_RECIPES+"  otro-original:"))
    originals={p:p.read_bytes() for p in [*sorted((plugin/"item").glob("*.yml")),station]}
    assert module.detect_forge(plugin,None)==station
    module.install(plugin,station,False)
    assert all(p.read_bytes()==old for p,old in originals.items()),"dry run altered files"
    module.install(plugin,station,True)
    assert (plugin/".hydev-backups").exists()
    for kind in ("MATERIAL","TOOL","GEM_STONE"):
        loaded=yaml.safe_load((plugin/"item"/f"{kind}.yml").read_text("utf-8"))
        assert loaded
        source=yaml.safe_load((pack/f"{kind}_MINERIA_NUEVOS.yml").read_text("utf-8"))
        assert set(source)<=set(loaded)
    material=yaml.safe_load((plugin/"item/MATERIAL.yml").read_text("utf-8"))
    tool=yaml.safe_load((plugin/"item/TOOL.yml").read_text("utf-8"))
    assert material["PALADIO"]["base"]["name"]=="Paladio original"
    assert material["COMPACTADOR"]["base"]["name"]=="Compactador original"
    assert "hydev.mineria.hechizados" in material["COMPACTADOR"]["base"]["permission"]
    assert tool["TALADRO"]["base"]["unbreakable"] is True
    assert tool["PICO_GEMAS"]["base"]["unbreakable"] is True
    assert tool["TALADRO"]["base"]["name"]=="Taladro original"
    assert "hydev.mineria.paladio" in tool["TALADRO"]["base"]["permission"]
    assert tool["PICO_GEMAS"]["base"]["name"]=="Pico Perdido original"
    assert "hydev.mineria.resonancia" in tool["PICO_GEMAS"]["base"]["permission"]
    dedicated = station.with_name("forja-minera.yml")
    assert station.read_bytes() == originals[station]
    definitions=yaml.safe_load(dedicated.read_text("utf-8"))
    assert module.detect_forge(plugin,None) == station
    assert len(definitions["recipes"]) == 17
    gem_forge = station.with_name("forja-gemas.yml")
    gem_definitions = yaml.safe_load(gem_forge.read_text("utf-8"))
    assert len(gem_definitions["recipes"]) == 17
    assert all(module.gem_output(recipe) for recipe in gem_definitions["recipes"].values())
    assert not any(module.gem_output(recipe) for recipe in definitions["recipes"].values())
    assert gem_definitions["gui-layout"]["items"]["recipe"]["upgrade"]["lore"]
    assert len(yaml.safe_load((plugin/"item/reliquia.yml").read_text())) == 5
    assert "BRUJULA_GEOLOGICA" not in tool
    assert "Linterna de Mitrilo" in tool["FAROL_MITRILO"]["base"]["name"]
    assert "brujula-geologica" not in definitions["recipes"] and "farol-mitrilo" not in definitions["recipes"]

    for item, count in {"TALADRO":1, "TALADRO_REFORZADO":2, "TALADRO_CALIBRADO":3,
                        "PICO_GEMAS":1, "PICO_MITRILO":1, "PICO_MITRILO_TEMPLADO":2,
                        "PICO_AMATISTA":1, "FAROL_MITRILO":1, "BARRENA_MITRILO":1}.items():
        base = tool[item]["base"]
        assert base["gem-sockets"] == ["1"] * count
        assert base["lore-format"] == "herramienta-minera"
        assert base["revision-id"] >= 8 and any("ᴇsᴛᴀᴅí" in line for line in base["lore"])
        assert base["lore"].count("&f") >= 3
        rows, spans = module.lines_and_sections((plugin/"item/TOOL.yml").read_text(), module.TOP_ITEM)
        start, end = spans[item]
        assert "    gem-sockets:\n" + "    - '1'\n" * count in "".join(rows[start:end])
    fmt = yaml.safe_load((plugin/"language/lore-formats/herramienta-minera.yml").read_text())["lore-format"]
    assert {"#gem-stones#", "#lore#", "#attack-damage#", "#pickaxe-power#"} <= set(fmt)
    assert "lingote-mitrilo" not in definitions["recipes"] and "cristal-mitrilo" not in definitions["recipes"]
    installed_gems=yaml.safe_load((plugin/"item/GEM_STONE.yml").read_text())
    assert installed_gems["GEMA_RUBI_1"]["base"]["name"] == "Rubí personalizado"
    branches=yaml.safe_load((pack/"GEM_STONE_RAMAS_MINERAS.yml").read_text())
    assert len(branches)==17 and all(installed_gems[k]==v and v["base"]["lore"] and v["base"]["gem-color"]=="1" for k,v in branches.items())
    assert "GEMA_ANTIGUA" in installed_gems and "GEMA_RUBI_3" in installed_gems
    assert definitions["gui-layout"]["name"]=="Forja Minera"
    recipe_ui = definitions["gui-layout"]["items"]["recipe"]
    assert recipe_ui["upgrade"]["name"] and recipe_ui["upgrade"]["lore"]
    assert recipe_ui["craft"]["name"] and recipe_ui["craft"]["name_multiple"]
    assert isinstance(recipe_ui["craft"]["lore"], list)
    assert "otro-original" not in definitions["recipes"]
    assert installed_gems["GEMA_RUBI_1"]["base"]["lore"] and installed_gems["GEMA_RUBI_1"]["base"]["lore-format"] == "gema-minera"
    assert "FRAGMENTO_PICO_PERDIDO" in str(definitions["recipes"]["picoperdido"])
    assert "hydev.mineria.resonancia" in str(definitions["recipes"]["picoperdido"])
    assert "hydev.mineria.ingenieria" in str(definitions["recipes"]["linterna-mitrilo"])
    assert "hydev.mineria.duendes" in str(definitions["recipes"]["taladro-reforzado"])
    assert "hydev.mineria.resonancia" in str(definitions["recipes"]["taladro-calibrado"])
    upgrades = {"taladro-reforzado", "taladro-calibrado", "pico-mitrilo-templado"}
    assert {key for key, recipe in definitions["recipes"].items() if recipe["crafting-time"] == 0} == upgrades
    # Existing installs with the dev8 layout lacked the mandatory upgrade view.
    custom = dedicated.read_text().replace("name: 'Forja Minera'", "name: 'Mi Forja'")
    upgrade = definitions["gui-layout"]["items"]["recipe"]["upgrade"]
    legacy_data = yaml.safe_load(custom)
    legacy_data["gui-layout"]["items"]["recipe"].pop("upgrade")
    legacy = "# Comentario del servidor\n" + yaml.safe_dump(legacy_data, allow_unicode=True, sort_keys=False)
    repaired = module.repair_recipe_view(legacy, custom)
    legacy_data["gui-layout"]["items"]["recipe"]["upgrade"] = upgrade
    assert yaml.safe_load(repaired) == legacy_data
    assert "# Comentario del servidor" in repaired
    assert module.repair_recipe_view(repaired, custom) == repaired
    assert module.repair_recipe_view(custom, dedicated.read_text()) == custom
    # Verify the installer also repairs an existing station, preserving its layout.
    # Keep the original line-oriented recipe formatting required by the installer.
    legacy = custom.replace(
        "      upgrade:\n        name: '&f{name}'\n        lore: ['{conditions}', '{ingredients}', '{lore}', '&eClic para mejorar']\n", "")
    assert "upgrade" not in yaml.safe_load(legacy)["gui-layout"]["items"]["recipe"]
    retired = """  brujula-geologica:
    output: 'mmoitems{type=TOOL,id=BRUJULA_GEOLOGICA}'
    crafting-time: 15
  farol-mitrilo:
    output: 'mmoitems{type=TOOL,id=FAROL_MITRILO}'
    crafting-time: 15
"""
    legacy = legacy.replace("recipes:\n", "recipes:\n" + retired, 1)
    dedicated.write_text(legacy)
    # Known retired offers are removed in other stations, preserving everything else.
    extra_station = station.with_name("legacy-mining.yml")
    extra_station.write_text("recipes:\n" + retired + "  otro:\n    output: 'vanilla{type=STONE}'\n")
    module.install(plugin, station, True)
    assert set(yaml.safe_load(extra_station.read_text())["recipes"]) == {"otro"}
    repaired = yaml.safe_load(dedicated.read_text())
    assert repaired["gui-layout"]["name"] == "Mi Forja"
    assert repaired["gui-layout"]["items"]["recipe"]["upgrade"] == upgrade
    assert repaired["recipes"] == definitions["recipes"]
    dedicated.write_text(dedicated.read_text().replace("name: 'Mi Forja'", "name: 'Forja Minera'"))
    before = dedicated.read_text()
    dedicated.write_text(before.replace("crafting-time: 0", "crafting-time: 20"))
    module.install(plugin,station,True)
    migrated = yaml.safe_load(dedicated.read_text())
    assert migrated == definitions
    # Even an equivalent old inline list is written in the owner's block format.
    toolfile = plugin / "item/TOOL.yml"
    toolfile.write_text(toolfile.read_text().replace("    gem-sockets:\n    - '1'\n",
                                                   "    gem-sockets: ['1']\n", 1))
    module.install(plugin, station, True)
    assert "    gem-sockets: [" not in toolfile.read_text()
    snapshot={p:p.read_bytes() for p in [*originals, dedicated, gem_forge, plugin/"item/reliquia.yml"]}
    module.install(plugin,station,True)
    assert all(p.read_bytes()==data for p,data in snapshot.items()),"second install changed YAML"
template=(pack/"forja-minera.yml").read_text("utf-8")
for legacy in (
        "gui-layout:\n  items:\n    recipe: {slots: [10], craft: {name: Custom}} # conserva\n",
        "gui-layout:\n  items:\n    recipe:\n      craft: {name: Personalizado}\n      slots: [10]"):
    expected=module.strict_yaml(legacy)
    expected["gui-layout"]["items"]["recipe"]["upgrade"]=module.strict_yaml(template)["gui-layout"]["items"]["recipe"]["upgrade"]
    fixed=module.repair_recipe_view(legacy, template)
    assert module.strict_yaml(fixed)==expected
    assert module.repair_recipe_view(fixed, template)==fixed
custom_upgrade="gui-layout:\n  items:\n    recipe:\n      upgrade: {name: Personalizado, lore: [custom]}\n"
assert module.repair_recipe_view(custom_upgrade, template)==custom_upgrade
print("PASS Hydev mining integration: live reward nodes, 7 MM skills and idempotent backed-up MMOItems install")

for permissions in ("    permission: [otra] # permiso original", "    permission: # original\n      - otra"):
    sample = "TALADRO:\n  base:\n" + permissions + "\n"
    changed, _ = module.patch_permission(sample, "TALADRO", "hydev.mineria.paladio")
    assert changed.count("permission:") == 1
    assert set(yaml.safe_load(changed)["TALADRO"]["base"]["permission"]) == {"otra", "hydev.mineria.paladio"}
    assert module.patch_permission(changed, "TALADRO", "hydev.mineria.paladio")[0] == changed

for existing in ("", "    permission: [original]\n"):
    old = "TALADRO:\n  base:\n" + existing + "    item-permissions:\n    - hydev.mineria.paladio\n"
    updated, changed = module.patch_permission(old, "TALADRO", "hydev.mineria.paladio")
    assert changed and "item-permissions:" not in updated
    assert set(yaml.safe_load(updated)["TALADRO"]["base"]["permission"]) == ({"original"} if existing else set()) | {"hydev.mineria.paladio"}

# AUD-02: same semantic ID in all supported spelling variants; retain server-specific model.
for quoted in ('MITRILO', '"MITRILO"', "'MITRILO'"):
    before = f"{quoted}:\n  base:\n    material: STONE\n    custom-model-data: 123\nOTHER:\n  base:\n    material: DIRT\n"
    incoming = "MITRILO:\n  base:\n    material: DIAMOND\n"
    merged, updated, added = module.merge_items(before, incoming, "MATERIAL")
    assert updated == ["MITRILO"] and not added
    assert module.strict_yaml(merged)["MITRILO"]["base"] == {"material": "DIAMOND", "custom-model-data": 123}
    assert "OTHER:\n  base:\n    material: DIRT\n" in merged
    assert module.merge_items(merged, incoming, "MATERIAL")[0] == merged
for malformed in ('MITRILO:\n  base: {}\n"MITRILO":\n  base: {}\n',
                  "MITRILO:\n  base:\n    material: STONE\n    material: DIRT\n",
                  "MITRILO: {base: {material: STONE}}\n"):
    try:
        module.merge_items(malformed, incoming, "MATERIAL")
    except ValueError:
        pass
    else:
        raise AssertionError("Unsafe YAML accepted")
print("PASS AUD-02: quoted IDs, preserved custom model, duplicate and unsupported YAML rejection")

# Update previous tools without losing socket capacity, original colors or unrelated data.
original = """PICO_GEMAS:
  base:
    material: DIAMOND_PICKAXE
    revision-id: 14
    gem-sockets: [Red, 1, '1']
    custom-model-data: 123
    lore: ['Mi lore']
PICO_MITRILO_TEMPLADO:
  base:
    material: NETHERITE_PICKAXE
    revision-id: 11
    gem-sockets: [Blue, '1']
    custom-model-data: 456
OTHER:
  base:
    material: STICK
"""
incoming = (pack/"TOOL_MINERIA_NUEVOS.yml").read_text()
legacy = (pack/"TOOL_EXISTENTES_PRESENTACION.yml").read_text()
prepared = module.prepare_tool_definitions(original, incoming, legacy)
updated = module.merge_items(original, prepared, "TOOL")[0]
data = module.strict_yaml(updated)
assert data["PICO_GEMAS"]["base"]["gem-sockets"] == ["Red", "1", "1"]
assert data["PICO_GEMAS"]["base"]["revision-id"] == 15
assert data["PICO_GEMAS"]["base"]["custom-model-data"] == 123
assert "Mi lore" in data["PICO_GEMAS"]["base"]["lore"]
assert data["PICO_MITRILO_TEMPLADO"]["base"]["gem-sockets"] == ["Blue", "1", "1"]
assert data["PICO_MITRILO_TEMPLADO"]["base"]["revision-id"] == 12
assert data["PICO_MITRILO_TEMPLADO"]["base"]["custom-model-data"] == 456
assert data["OTHER"] == module.strict_yaml(original)["OTHER"]
assert "TALADRO" not in data
prepared_again = module.prepare_tool_definitions(updated, incoming, legacy)
assert module.merge_items(updated, prepared_again, "TOOL")[0] == updated
print("PASS mining tool presentation: real string-color sockets, native lore and safe revision migration")

# Rev 7 original tools: remove the known old generated section, not the original lore.
for item in ("TALADRO", "PICO_GEMAS"):
    previous = module.PREVIOUS_TOOL_LORE[item]
    old = yaml.safe_dump({item: {"base": {"revision-id": 7, "gem-sockets": ["1"],
                          "lore": ["Mi historia", *previous, "Mi firma"]}}},
                         allow_unicode=True, sort_keys=False)
    refreshed = module.prepare_tool_definitions(old, incoming, legacy)
    new = module.strict_yaml(refreshed)[item]["base"]
    wanted = module.strict_yaml(legacy)[item]["base"]["lore"]
    assert new["lore"] == ["Mi historia", *wanted, "Mi firma"]
    assert new["revision-id"] == 8
    assert new["lore"].count("&f") >= 3 and not any(line in new["lore"] for line in previous)
    merged = module.merge_items(old, refreshed, "TOOL")[0]
    assert module.merge_items(merged, module.prepare_tool_definitions(merged, incoming, legacy), "TOOL")[0] == merged

# Check every shipped variant, not only the installer output.
for file in (pack/"TOOL_MINERIA_NUEVOS.yml", pack/"TOOL_EXISTENTES_PRESENTACION.yml",
             pack.parent/"TOOL_MITRILO.yml", pack.parent/"TOOL_TALADRO_MEJORAS.yml"):
    source = file.read_text()
    assert "    gem-sockets: [" not in source
    for item, template in module.strict_yaml(source).items():
        base = template["base"]
        assert base["revision-id"] == 8
        assert all(slot == "1" for slot in base["gem-sockets"])
        assert base["lore"][0] == "&f" and base["lore"][-1] == "&f"
        for i, line in enumerate(base["lore"]):
            if "ᴇsᴛᴀᴅísᴛɪᴄᴀs" in line or "ʜᴀʙɪʟɪᴅᴀᴅ" in line:
                assert base["lore"][i-1] == "&f" and base["lore"][i+1] == "&f"
print("PASS revision 8: spaced lore, quoted block sockets, legacy lore migration and idempotence")

# Dedicated forge migration: preserve custom costs, other recipes, custom gem stats,
# transfer recipes from legacy stations, maintain both station layouts and idempotency.
with tempfile.TemporaryDirectory() as temp:
    plugin = Path(temp)/"MMOItems"
    (plugin/"item").mkdir(parents=True)
    (plugin/"crafting-stations").mkdir()
    (plugin/"item/MATERIAL.yml").write_text("PALADIO: {base: {material: IRON_INGOT}}\nMITRILO: {base: {material: PRISMARINE_CRYSTALS}}\nAMATISTA_RESONANTE: {base: {material: AMETHYST_SHARD}}\n")
    gem_catalog = plugin/"item/GEM_STONE.yml"
    gem_catalog.write_text("GEMA_RUBI_1:\n  base:\n    material: PAPER\n    attack-damage: 37\n")
    stations=plugin/"crafting-stations"
    prior=(pack/"forja-minera.yml").read_text()
    old_gem=yaml.safe_load((pack/"forja-gemas.yml").read_text())["recipes"]["gema-veta-ii"]
    custom={**old_gem,"crafting-time": 42}
    dungeon={"output":"mmoitems{type=GEM_STONE,id=GEMA_RUBI_2}","crafting-time":7,
             "ingredients":["mmoitem{type=GEM_STONE,id=GEMA_RUBI_1,amount=3}"]}
    non_gem={"output":"mmoitems{type=TOOL,id=PICO_MITRILO}", "ingredients":["mmoitem{type=GEM_STONE,id=GEMA_RUBI_1,amount=1}"]}
    legacy=stations/"forjaminera.yml"
    legacy.write_text(module.replace_recipe_map(prior, {**module.strict_yaml(prior)["recipes"], "gema-veta-ii":custom}))
    original=stations/"forja.yml"
    original.write_text(yaml.safe_dump({"name":"Forja original","recipes":{"dungeon_ruby":dungeon,"other":non_gem},"gui-layout":{"slots":54}},sort_keys=False))
    gem_only=stations/"gemas-viejas.yml";gem_only.write_text(yaml.safe_dump({"recipes":{"dungeon_ruby":dungeon}}))
    initial={p:p.read_bytes() for p in [gem_catalog,legacy,original,gem_only]}
    module.install_gem_forge(plugin,False)
    assert all(p.read_bytes()==v for p,v in initial.items()) and not (stations/"forja-gemas.yml").exists()
    module.install_gem_forge(plugin,True)
    migrated=module.strict_yaml((stations/"forja-gemas.yml").read_text())["recipes"]
    assert len(migrated)==17
    assert migrated["gema-veta-ii"]==custom and migrated["dungeon_ruby"]==dungeon
    assert "gema-rubi-2" not in migrated
    assert module.strict_yaml(original.read_text())["recipes"] == {"other":non_gem}
    assert module.strict_yaml(original.read_text())["gui-layout"] == {"slots":54}
    assert module.strict_yaml(legacy.read_text())==module.strict_yaml(prior)
    assert module.strict_yaml(gem_only.read_text())["recipes"] == {}
    assert module.strict_yaml(gem_catalog.read_text())["GEMA_RUBI_1"]["base"]["attack-damage"]==37
    ids=set(module.strict_yaml(gem_catalog.read_text()))
    assert all(module.gem_output(recipe) in ids for recipe in migrated.values())
    assert not any(module.gem_output(recipe).endswith("_IV") or module.gem_output(recipe)=="GEMA_VOLCANITA" for recipe in migrated.values())
    snapshots={p:p.read_bytes() for p in [gem_catalog,legacy,original,gem_only,stations/"forja-gemas.yml"]}
    module.install_gem_forge(plugin,True)
    assert all(p.read_bytes()==v for p,v in snapshots.items()),"gem migration is not idempotent"
print("PASS dedicated gem forge: custom recipes moved, duplicate removed, other recipes and gem stats preserved")
