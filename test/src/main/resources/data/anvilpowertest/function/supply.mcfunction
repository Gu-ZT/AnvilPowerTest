# 中间的输电塔只传电。潜行空手右击开启局部供电，两灯合计需求超过发电量。
setblock ~-7 ~ ~10 anvilpowertest:generator keep
setblock ~ ~ ~10 anvilpowertest:transmitter keep
setblock ~ ~ ~12 anvilpowertest:lamp keep
setblock ~4 ~ ~10 anvilpowertest:distributor keep
setblock ~6 ~ ~10 anvilpowertest:lamp keep
