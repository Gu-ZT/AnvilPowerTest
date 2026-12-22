# 3x3 grid with a 4-block pitch. Look south (+Z) from above on flat ground.
setblock ~-4 ~ ~7 anvilpowertest:link_relay keep
setblock ~ ~ ~7 anvilpowertest:link_relay keep
setblock ~4 ~ ~7 anvilpowertest:link_relay keep
setblock ~-4 ~ ~11 anvilpowertest:link_relay keep
setblock ~ ~ ~11 anvilpowertest:link_relay keep
setblock ~4 ~ ~11 anvilpowertest:link_relay keep
setblock ~-4 ~ ~15 anvilpowertest:link_relay keep
setblock ~ ~ ~15 anvilpowertest:link_relay keep
setblock ~4 ~ ~15 anvilpowertest:link_relay keep
# The mobile relay travels along X, entering and leaving the eastern side of the grid.
execute align xyz positioned ~0.5 ~0.2 ~0.5 run summon anvilpowertest:link_relay_drone ~9 ~ ~9
