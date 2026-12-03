# Redstone benchmark: a 48x48 dust grid toggled by a redstone block every 4 ticks (+ lamps, repeaters, pistons)
forceload add 192 0 255 63
fill 196 150 -2 251 150 51 minecraft:smooth_stone
fill 196 151 -2 251 156 51 minecraft:air
fill 200 151 0 247 151 47 minecraft:redstone_wire
fill 200 151 49 247 151 49 minecraft:repeater[facing=south]
fill 200 151 50 247 151 50 minecraft:redstone_lamp
fill 200 152 0 247 152 0 minecraft:air
fill 249 151 0 249 151 47 minecraft:sticky_piston[facing=east]
