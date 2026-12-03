package main

// Presets of the mod, weakest first (ids of dev.optimized.mod.config.Preset).
var presets = []string{"off", "safe", "balanced", "aggressive"}

const defaultPreset = "aggressive"

// modFeature mirrors dev.optimized.mod.config.Feature: the installer writes the same settings file the mod reads.
// Titles and descriptions are in ui/i18n.js. features_test.go checks this list against Feature.java.
type modFeature struct {
	ID string `json:"id"`
	// Minimum is the weakest preset that includes the feature.
	Minimum string `json:"minimum"`
	// Visual features change the picture compared to vanilla.
	Visual bool `json:"visual"`
	// Live features apply immediately in game; the others after a restart.
	Live bool `json:"live"`
}

var modFeatures = []modFeature{
	{"memory", "safe", false, false},
	{"redstone", "safe", false, true},
	{"mob_ai", "safe", false, true},
	{"explosions", "safe", false, true},
	{"block_entity_sleep", "safe", false, true},
	{"entity_collisions", "safe", false, true},
	{"block_collisions", "safe", false, true},
	{"chunk_saving", "safe", false, true},
	{"fast_chunk_loading", "safe", false, false},
	{"poi_index", "safe", false, true},
	{"gl_state_cache", "safe", false, false},
	{"sign_text", "safe", false, true},
	{"chunk_draw_lists", "safe", false, true},
	{"face_culling", "safe", false, true},
	{"fast_models", "safe", false, true},
	{"parallel_models", "safe", false, true},
	{"biome_blend", "safe", false, true},
	{"light_cache", "safe", false, true},
	{"particle_physics", "safe", false, true},
	{"ambient_particles", "safe", false, true},
	{"background_fps", "balanced", false, true},
	{"baked_chests", "aggressive", true, false},
	{"nvidium", "aggressive", false, false},
	{"lod", "aggressive", true, true},
	{"sign_text_distance", "aggressive", true, true},
	{"occlusion_culling", "aggressive", true, true},
}

// LOD distances the mod accepts, in chunks (OptimizedConfig.LOD_DISTANCES).
var lodDistances = []int{32, 64, 128, 256}

const defaultLodDistance = 64

func presetRank(id string) int {
	for i, p := range presets {
		if p == id {
			return i
		}
	}
	return -1
}

// includedIn is Feature.includedIn: every feature of the preset's strength or weaker, nothing for "off".
func (f modFeature) includedIn(preset string) bool {
	return preset != "off" && presetRank(preset) >= presetRank(f.Minimum)
}
