"""Mining Luck is a real AuraSkills statistic, not a parallel progression menu."""
from pathlib import Path
import yaml
root=Path(__file__).resolve().parents[1]
src=root/"src/main/java/dev/hydev/spectrecore"
resources=root/"src/main/resources"
cfg=yaml.safe_load((resources/"modules/tesoros/mineria.yml").read_text(encoding="utf-8"))
rewards=yaml.safe_load((root/"integracion-auraskills/rewards/mining.yml").read_text(encoding="utf-8"))
mobs=yaml.safe_load((root/"integracion-mythicmobs/HYDEV_MINERIA.yml").read_text(encoding="utf-8"))
materials=yaml.safe_load((root/"integracion-mmoitems/MATERIAL_MINERIA.yml").read_text(encoding="utf-8"))
assert rewards["patterns"] == [
    {"type":"stat","stat":"toughness","value":1,"pattern":{"interval":1}},
    {"type":"stat","stat":"luck","value":1,"pattern":{"interval":2}}
]
assert 30 not in rewards.get("levels",{})
assert "tesoromineria1" not in str(rewards)
assert set(mobs)=={"HYDEV_DUENDE_MINERO","HYDEV_PROSPECTOR_ANTIGUO","HYDEV_PROSPECTOR_MITRILO"}
assert {"CHATARRA_MECANICA","CHATARRA_ANTIGUA","FRAGMENTO_PICO_PERDIDO"}==set(materials)
assert all(m["Options"]["PreventOtherDrops"] for m in mobs.values())
assert cfg["probabilidades"]["mineria"]=={"tier1":1.25,"tier2":2.0,"tier3":3.0}
assert cfg["tesoros"]["id"]=="PALADIO" and cfg["mitrilo"]["id"]=="MITRILO"
assert cfg["encuentros"]["max-activos"]<=16
assert cfg["encuentros"]["duende"]["mob"] in mobs
assert cfg["encuentros"]["prospector"]["mob"] in mobs
assert cfg["encuentros"]["prospector"]["botin"]["paladio"]["id"]=="PALADIO"
mithril=cfg["encuentros"]["prospector-mitrilo"]
assert mithril["mob"]=="HYDEV_PROSPECTOR_MITRILO"
assert set(mithril["menas"])=={"LAPIS_ORE","DEEPSLATE_LAPIS_ORE","REDSTONE_ORE","DEEPSLATE_REDSTONE_ORE"}
assert mithril["probabilidad"]==3 and mithril["recarga-segundos"]==120
assert mithril["botin"]=={
    "mitrilo":{"tipo":"MATERIAL","id":"MITRILO","nombre":"Mitrilo","probabilidad":100.0,"minimo":2,"maximo":4},
    "cenit":{"tipo":"CONSUMABLE","id":"MEJORA_ARMA1","nombre":"Cénit","probabilidad":12.0,"minimo":1,"maximo":1},
}
assert "Drops" not in mobs[mithril["mob"]]
assert all(not set(mithril["menas"]) & set(cfg["encuentros"][k]["menas"]) for k in ("duende","prospector"))
for key in ("hallazgos","encuentros","botin"):
    assert 0<=cfg["suerte"][key]["incremento-relativo-por-punto"]<=10
    assert 1<=cfg["suerte"][key]["multiplicador-maximo"]<=5
for key in ("paladio","mitrilo"):
    assert 0<=cfg["suerte"]["cantidad-"+key]["maximo-porcentaje"]<=100
mining=(src/"mining/MiningModule.java").read_text(encoding="utf-8")
encounters=(src/"mining/MiningEncounters.java").read_text(encoding="utf-8")
rules=(src/"mining/MiningLuckRules.java").read_text(encoding="utf-8")
aura=(src/"integration/AuraSkillsBridge.java").read_text(encoding="utf-8")
assert "getStatLevel(Stats.LUCK)" in aura
assert "new MiningEncounters(plugin, luck)" in mining
assert "MiningLuckRules.chance(" in mining and "MiningLuckRules.quantity(" in mining
assert "MithrilAutomationGuard.active()" in mining
assert "placed.consume(block)" in mining and "Material.OBSIDIAN" in mining
assert "ThreadLocalRandom.current().nextDouble(100)" in encounters
assert "MiningLuckRules.chance(" in encounters and "MiningLuckRules.quantity(" in encounters
assert "getPersistentDataContainer()" in encounters and "EntityDeathEvent" in encounters
assert "event.getDrops().clear()" in encounters and "getKiller()" in encounters
assert 'case "prospector-mitrilo" -> progression.meets(player,"mitrilo") && progression.mithrilContract(player)' in encounters
assert 'if(kind.equals("prospector-mitrilo") && !canEncounter(owner,kind))return;' in encounters
assert 'type.equals("CONSUMABLE") && id.equals("MEJORA_ARMA1")' in encounters
assert 'reward(owner,kind,"mitrilo",stat);' in encounters and 'reward(owner,kind,"cenit",stat);' in encounters
assert encounters.index('player.getInventory().addItem(item)') < encounters.index('if(cenit) {')
assert 'return progression.mithrilContract(player);' in mining
assert "maxMultiplier" in rules and "bonusCapPercent" in rules
assert "qualityRoll" in rules
assert "MiningLuckRules.qualityRoll(" in mining
assert cfg["suerte"]["calidad-gemas"] == {"puntos-por-luck":.05,"maximo-puntos":5.0}

assert not (resources/"ui/progreso-mineria.yml").exists(), "AuraSkills owns the progression menu"
progress=yaml.safe_load((resources/"modules/trabajos/config.yml").read_text(encoding="utf-8"))
levels=progress["progresion-mineria"]
assert {k:levels[k] for k in ("inicial","paladio","duendes","resonancia","mitrilo","arcana","ingenieria")}=={
    "inicial":1,"paladio":6,"duendes":12,"resonancia":15,"mitrilo":18,"arcana":22,"ingenieria":25}
assert progress["taller-minero"]["nivel-minimo"]==3
assert not (resources/"ui/progreso-mineria.yml").exists()
resonance=yaml.safe_load((resources/"modules/resonancia/config.yml").read_text(encoding="utf-8"))
assert resonance["gemas"]["pico"]=="PICO_GEMAS"
assert resonance["gemas"]["identificar-por"]=="id"
gem_items=yaml.safe_load((root/"integracion-mmoitems/GEM_STONE_PICO_PERDIDO.yml").read_text(encoding="utf-8"))
assert {gem for pool in resonance["gemas"]["ids"].values() for gem in pool}==set(gem_items)
drill=yaml.safe_load((root/"integracion-mmoitems/TOOL_TALADRO_MEJORAS.yml").read_text(encoding="utf-8"))
assert set(drill)=={"TALADRO_REFORZADO","TALADRO_CALIBRADO"}
recipes=yaml.safe_load((root/"integracion-mmoitems/RECETAS_FORJA_TALADRO.yml").read_text(encoding="utf-8"))["recipes"]
assert set(recipes)=={"taladro-reforzado","taladro-calibrado"}
lost=yaml.safe_load((root/"integracion-mmoitems/RECETA_PICO_PERDIDO.yml").read_text(encoding="utf-8"))["recipes"]["picoperdido"]
assert "id=PICO_GEMAS" in lost["output"] and any("FRAGMENTO_PICO_PERDIDO" in x for x in lost["ingredients"])
assert "TOOL:PICO_PERDIDO" not in (root/"integracion-mmoitems/RECETA_PICO_PERDIDO.yml").read_text(encoding="utf-8")
assert (src/"mining/MiningProgression.java").exists()
progress_java=(src/"mining/MiningProgression.java").read_text(encoding="utf-8")
assert "SkillLevelUpEvent" not in progress_java
assert 'player.hasPermission(permission(stage))' in progress_java
assert 'return "hydev.mineria."+stage;' in progress_java
assert sorted(rewards["levels"])==[1,3,6,10,12,15,18,22,25]
for level, stage in [(1,"inicial"),(3,"hechizados"),(6,"paladio"),(12,"duendes"),
                     (15,"resonancia"),(18,"mitrilo"),(22,"arcana"),(25,"ingenieria")]:
    prize=rewards["levels"][level][0]
    assert prize["type"]=="permission" and prize["value"] is True
    assert prize["permission"]=="hydev.mineria."+stage
    assert prize["menu_message"] and prize["chat_message"]
cenit = rewards["levels"][10][0]
assert cenit["type"] == "command" and cenit["executor"] == "console"
assert cenit["command"] == "mi give CONSUMABLE MEJORA_ARMA1 {player} 1"
assert "Cénit" in cenit["menu_message"]
assert "hydev.mineria.hechizados" in (src/"systems/MinerWorkshop.java").read_text(encoding="utf-8")
assets=root/"integracion-mmoitems/mineria-v2"
newtypes={name:yaml.safe_load((assets/name).read_text(encoding="utf-8")) for name in
        ("MATERIAL_MINERIA_NUEVOS.yml","GEM_STONE_MINERIA_NUEVOS.yml","TOOL_MINERIA_NUEVOS.yml")}
assert "AMATISTA_RESONANTE" in newtypes["MATERIAL_MINERIA_NUEVOS.yml"]
assert newtypes["GEM_STONE_MINERIA_NUEVOS.yml"] == gem_items
assert len(newtypes["TOOL_MINERIA_NUEVOS.yml"])==7
assert "PICO_GEMAS" not in newtypes["TOOL_MINERIA_NUEVOS.yml"]
assert "TALADRO" not in newtypes["TOOL_MINERIA_NUEVOS.yml"]
assert "PALADIO" not in newtypes["MATERIAL_MINERIA_NUEVOS.yml"]
assert (root/"integracion-mythicmobs/HYDEV_MINERIA_SKILLS.yml").is_file()
skills=yaml.safe_load((root/"integracion-mythicmobs/HYDEV_MINERIA_SKILLS.yml").read_text(encoding="utf-8"))
assert len(skills)>=7
for mob in mobs.values():
    assert len(mob["Skills"])>=3 and mob["Options"]["NoAI"] is False
    assert "meleeattack" in mob["AIGoalSelectors"] and "players" in mob["AITargetSelectors"]
assert "progression.meets(player,\"mitrilo\")" in mining
assert "progression.meets(player,\"resonancia\")" in mining
assert "progression.meets(player,\"paladio\")" in mining
assert "progression.meets(player,\"ingenieria\")" in (src/"mining/MithrilLantern.java").read_text(encoding="utf-8")
drill_src=(src/"mining/StoneDrill.java").read_text(encoding="utf-8")
assert 'tier==3?"resonancia":tier==2?"duendes":"paladio"' in drill_src
assert "progression.meets(player,requiredStage)" in drill_src
print("PASS AuraSkills Luck: levels 1/3/6/10/12/15/18/22/25, old Pico identity, native encounters and stone drill")

assert cfg["geodas"]["avance-por-mena"] == .5 and cfg["geodas"]["radio-busqueda"] == 4
assert 1 <= len(cfg["geodas"]["modelo"]) <= 8
discover = mining.split("private void discoverGeode",1)[1].split("private boolean geodeRewardAvailable",1)[0]
assert 'progression.meets(player, "arcana")' in discover
assert "GeodeProgressRules.step(" in discover and "ThreadLocalRandom" not in discover
assert '"geode_chance"' in discover
assert discover.index("geodeProgress.advance") < discover.index("summonGeode(player,ore")
assert discover.index("geodeModels.show") < discover.index("geodeProgress.discovered")
models = (src/"mining/GeodeModels.java").read_text()
for guard in ("isChunkLoaded", "rayTraceBlocks", "regions.canBuild", "isAir()", "BlockDisplay.class", "Interaction.class", "setPersistent(false)", "setVisibleByDefault(false)", "player.showEntity", "max-modelos-activos"):
    assert guard in models, guard
assert "setType(" not in models and "spawnParticle" not in models
assert "geodeModels.clear()" in mining and "geodeModels.remove(player,key)" in mining
assert cfg["maestria"]["bonos-por-rango"] == [20,40,60,80,100]
assert set(cfg["maestria"]["ramas"]) == {"paladio","pico-perdido","gemas-mitrilo","mitrilo","geodas"}
# Mastery purchases are real shop actions in creative too; the previous silent
# SURVIVAL-only and LEFT-only gates made accessible icons appear broken.
mastery=(src/"mining/MiningMastery.java").read_text()
purchase=mastery.split("private Component purchase(",1)[1]
click=mastery.split("public void click(InventoryClickEvent event)",1)[1].split("public void drag(",1)[0]
assert "GameMode.SPECTATOR" in purchase and "GameMode.SURVIVAL" not in purchase
assert "ClickType.LEFT" in click and "ClickType.RIGHT" in click
assert "ClickType.SHIFT_LEFT" in click and "ClickType.SHIFT_RIGHT" in click
assert "holder.processing=true" in click and "holder.processing=false" in click
assert "event.setCancelled(true)" in click
assert "player.sendMessage(result)" in click and "open(player,b,result)" in click
assert "registerEvents(mastery,plugin)" in mining
assert "progression.lockDetail" in purchase and "contractMet(p,b)" in purchase
assert "balance.getAsDouble()<q.coins()" in purchase
assert "if(remaining>0)" in purchase
assert "return;" not in purchase, "Every purchase rejection must return a visible result"
assert purchase.index("journal.begin(") < purchase.index("economy.withdraw(") < purchase.index("setStorageContents(next)") < purchase.index("PersistentDataType.INTEGER,q.rank()+1") < purchase.index("p.saveData()")
assert "lore.add(feedback.decoration" in mastery
assert {"faltan-monedas","faltan-materiales","espectador","no-disponible"} <= set(cfg["maestria"]["menu"])
assert 'equalsIgnoreCase(mmo.type(item))' in mastery
assert "getBalance" in (src/"systems/EconomyBridge.java").read_text()
print("PASS Maestría: ordinary mouse clicks, creative purchases, visible refusals, confirmed cost and persistent rank")

assert "treasureCooldown.awarded" not in mining and "treasureCooldown.ready" not in mining
assert "relocated ||" in mining and "MithrilAutomationGuard.active()" in mining
hud = (src/"mining/GeodeProgress.java").read_text()
assert "PersistentDataType.LONG" in hud and "player.showBossBar" in hud and "hideBossBar" in hud
assert "geodeProgress.hide(event.getPlayer())" in mining and "geodeProgress.tick(player)" in mining
effects = (src/"mining/MiningDiscoveryEffects.java").read_text()
assert "player.spawnParticle" in effects and "Math.clamp(count, 0, 64)" in effects
assert "runTask" not in effects and "getWorld().spawn" not in effects
assert 'deliver.accept(player,gem);' in (src/"mining/MiningGems.java").read_text()
assert "MiningDiscoveryEffects.gem(player," in (src/"mining/MiningGems.java").read_text()
assert "geodas.probabilidad-porcentaje" in (src/"config/ModuleConfiguration.java").read_text()
print("PASS geodas: medidor persistente, migración, aparición autorizada y efectos acotados")
