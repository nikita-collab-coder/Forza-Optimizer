# Solid entities among the AI pen mobs (boats, shulkers): checks entity collisions where they matter
kill @e[tag=aisolid]
execute positioned 310 151 12 run summon minecraft:oak_boat ~ ~ ~ {Tags:["aisolid"]}
execute positioned 320 151 20 run summon minecraft:oak_boat ~ ~ ~ {Tags:["aisolid"]}
execute positioned 330 151 28 run summon minecraft:birch_boat ~ ~ ~ {Tags:["aisolid"]}
execute positioned 315 151 36 run summon minecraft:spruce_boat ~ ~ ~ {Tags:["aisolid"]}
execute positioned 325 151 6 run summon minecraft:shulker ~ ~ ~ {Tags:["aisolid"],NoAI:1b}
execute positioned 305 151 24 run summon minecraft:shulker ~ ~ ~ {Tags:["aisolid"],NoAI:1b}
execute positioned 335 151 16 run summon minecraft:shulker ~ ~ ~ {Tags:["aisolid"],NoAI:1b}
