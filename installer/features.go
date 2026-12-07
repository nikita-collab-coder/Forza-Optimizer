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
	// Experimental features are in no preset: only their own switch enables them.
	Experimental bool `json:"experimental"`
}

var modFeatures = []modFeature{
	{"memory", "safe", false, false, false},
	{"redstone", "safe", false, true, false},
	{"mob_ai", "safe", false, true, false},
	{"explosions", "safe", false, true, false},
	{"block_entity_sleep", "safe", false, true, false},
	{"entity_collisions", "safe", false, true, false},
	{"block_collisions", "safe", false, true, false},
	{"chunk_saving", "safe", false, true, false},
	{"fast_worldgen", "safe", false, true, false},
	{"fast_quit", "safe", false, true, false},
	{"fast_chunk_loading", "safe", false, false, false},
	{"packet_budget", "safe", false, true, false},
	{"poi_index", "safe", false, true, false},
	{"gl_state_cache", "safe", false, false, false},
	{"sign_text", "safe", false, true, false},
	{"chunk_draw_lists", "safe", false, true, false},
	{"face_culling", "safe", false, true, false},
	{"fog_culling", "safe", false, true, false},
	{"leaves_culling", "balanced", true, false, false},
	{"dynamic_lights", "aggressive", true, true, true},
	{"fast_models", "safe", false, true, false},
	{"parallel_models", "safe", false, true, false},
	{"biome_blend", "safe", false, true, false},
	{"light_cache", "safe", false, true, false},
	{"particle_physics", "safe", false, true, false},
	{"ambient_particles", "safe", false, true, false},
	{"background_fps", "balanced", false, true, false},
	{"baked_chests", "aggressive", true, false, false},
	{"nvidium", "aggressive", false, false, false},
	{"lod", "aggressive", true, true, false},
	{"sign_text_distance", "aggressive", true, true, false},
	{"occlusion_culling", "aggressive", true, true, false},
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
	return !f.Experimental && preset != "off" && presetRank(preset) >= presetRank(f.Minimum)
}
