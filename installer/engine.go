package main

import (
	"errors"
)

// Installation modes: the standalone launcher profile (own loader) and the Fabric mod.
const (
	modeStandalone = "standalone"
	modeFabric     = "fabric"
)

// installResult tells the caller what to say after an installation.
type installResult struct {
	// LegacyMissingJar lists Legacy Launcher folders where the version is not visible yet (no vanilla jar).
	LegacyMissingJar []string `json:"legacyMissingJar"`
	// ProfileAdded is true if the standalone official launcher profile was created or refreshed somewhere.
	ProfileAdded bool `json:"profileAdded"`
	// FabricProfileAdded is true if the Fabric official launcher profile was created or refreshed somewhere.
	FabricProfileAdded bool `json:"fabricProfileAdded"`
	// FabricLoader is the Fabric Loader profile id the Fabric option uses ("" if it was not installed).
	FabricLoader string `json:"fabricLoader"`
	// Conflicts lists other optimization mods found in the mods folders (some features give way to them).
	Conflicts []string `json:"conflicts"`
	// Shortcut is true if the Forza Optimizer shortcut was put on the desktop.
	Shortcut bool `json:"shortcut"`
	// Updated is the mod version an update installed, UpdatedFolders how many game folders got it.
	Updated        string `json:"updated,omitempty"`
	UpdatedFolders int    `json:"updatedFolders"`
}

// installAll installs the chosen modes into every target, then the mod settings (cfg; nil keeps the file as it is).
func installAll(b *bundle, targets []target, standalone, fabric, offline bool, cfg *modConfig) (installResult, error) {
	result := installResult{Conflicts: []string{}}
	if len(targets) == 0 || (!standalone && !fabric) {
		return result, Terr("err.noTargets")
	}
	total := 2 // vanilla game, settings
	if standalone {
		total += 3
	}
	if fabric {
		total += 2
	}
	var vanilla *vanillaSource
	for _, t := range targets {
		step := 0
		next := func(text string) {
			step++
			out.step(step, total, text)
		}
		out.log(T("log.target", t.Dir))
		if standalone {
			next(T("step.files"))
			if err := installFiles(b, t.Dir); err != nil {
				return result, err
			}
		}

		next(T("step.vanilla", b.Vanilla.ID))
		var source *vanillaSource
		if offline {
			out.log(T("log.offline"))
		} else if s, err := ensureVanilla(b, t.Dir, vanilla); err != nil {
			out.log(T("log.vanillaFailed", b.Vanilla.ID, err))
		} else {
			source, vanilla = s, s
		}

		if standalone {
			next(T("step.versionJar"))
			if source == nil {
				out.log(T("log.versionJarSkip", b.Vanilla.ID))
				if t.has(labelLegacy) {
					result.LegacyMissingJar = append(result.LegacyMissingJar, t.Dir)
				}
			} else if err := installVersionJar(b, t.Dir, source); err != nil {
				return result, err
			} else {
				out.log(T("log.versionJarReady", b.ProfileID, b.ProfileID))
			}

			next(T("step.profile"))
			n, err := registerProfiles(b, t.Dir)
			if err != nil {
				out.log(err.Error())
			}
			if n > 0 {
				result.ProfileAdded = true
				out.log(T("log.profileAdded", b.ProfileName))
			} else {
				out.log(T("log.noProfiles"))
			}
		}

		if fabric {
			next(T("step.fabric"))
			loader, err := installFabric(b, t.Dir, source)
			if err != nil {
				return result, err
			}
			result.FabricLoader = loader
			next(T("step.fabricProfile"))
			n, err := registerFabricProfile(b, t.Dir, loader)
			if err != nil {
				out.log(err.Error())
			}
			if n > 0 {
				result.FabricProfileAdded = true
				out.log(T("log.profileAdded", b.Fabric.ProfileName))
			} else {
				out.log(T("log.noProfiles"))
			}
			for _, name := range conflictingModsIn(t.Dir) {
				out.log(T("log.conflict", name))
				result.Conflicts = appendUnique(result.Conflicts, name)
			}
		}

		next(T("step.config"))
		if cfg != nil {
			for _, file := range configFiles(b, t.Dir) {
				if err := cfg.save(file); err != nil {
					return result, err
				}
				out.log(T("log.configSaved", file))
			}
		}
	}
	return result, nil
}

func appendUnique(list []string, s string) []string {
	for _, x := range list {
		if x == s {
			return list
		}
	}
	return append(list, s)
}

// uninstallAll removes both modes of Forza Optimizer from every target; the mod settings and LOD data stay (they are
// tiny and are reused if the mod is installed again), and so does Fabric Loader.
func uninstallAll(b *bundle, targets []target) error {
	var errs []error
	for _, t := range targets {
		out.log(T("cli.removing", t.Dir))
		if err := uninstall(b, t.Dir); err != nil {
			out.log(err.Error())
			errs = append(errs, err)
		}
		if err := uninstallFabric(t.Dir); err != nil {
			out.log(err.Error())
			errs = append(errs, err)
		}
	}
	return errors.Join(errs...)
}
