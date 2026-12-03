# AI benchmark: 300 mobs with AI in a closed 40x40 pen (zombies, villagers, cows, sheep, chickens)
kill @e[tag=aibench]
kill @e[tag=aisolid]
kill @e[type=minecraft:item,x=288,y=140,z=-8,dx=64,dy=40,dz=64]
forceload add 288 0 351 63
fill 296 150 -2 343 150 45 minecraft:grass_block
fill 296 151 -2 343 160 45 minecraft:air
fill 296 151 -2 343 153 -2 minecraft:glass
fill 296 151 45 343 153 45 minecraft:glass
fill 296 151 -2 296 153 45 minecraft:glass
fill 343 151 -2 343 153 45 minecraft:glass
execute positioned 300 151 2 run function bench:ai_row
execute positioned 300 151 10 run function bench:ai_row
execute positioned 300 151 18 run function bench:ai_row
execute positioned 300 151 26 run function bench:ai_row
execute positioned 300 151 34 run function bench:ai_row
execute positioned 300 151 40 run function bench:ai_row
