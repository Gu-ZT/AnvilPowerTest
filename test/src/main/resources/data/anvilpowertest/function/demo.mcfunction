# Optional creative-mode test scene on flat ground. Stand facing south (+Z).
function anvilpowertest:kit
setblock ~-4 ~ ~12 anvilpowertest:generator keep
setblock ~2 ~ ~12 anvilpowertest:relay keep
setblock ~5 ~ ~12 anvilpowertest:lamp keep
execute align xyz positioned ~0.5 ~0.2 ~0.5 run summon anvilpowertest:relay_drone ~7 ~ ~8
execute align xyz positioned ~0.5 ~0.2 ~0.5 run summon anvilpowertest:drone ~-9 ~ ~7
