package main

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"strings"
	"sync"
	"time"
)

// Languages of the installer. The window texts live in ui/i18n.js; these are the messages produced by the Go side
// (installation log, errors, console mode).
const (
	langEnglish   = "en"
	langUkrainian = "uk"
	langRussian   = "ru"
)

var supportedLanguages = []string{langEnglish, langUkrainian, langRussian}

var (
	langMu      sync.RWMutex
	currentLang = langEnglish
)

func setLanguage(lang string) {
	langMu.Lock()
	defer langMu.Unlock()
	currentLang = normalizeLanguage(lang)
}

func language() string {
	langMu.RLock()
	defer langMu.RUnlock()
	return currentLang
}

func normalizeLanguage(lang string) string {
	for _, l := range supportedLanguages {
		if l == lang {
			return l
		}
	}
	return langEnglish
}

// T returns the message for key in the current language, formatted with args.
func T(key string, args ...any) string {
	lang := language()
	text, ok := messages[lang][key]
	if !ok {
		text, ok = messages[langEnglish][key]
	}
	if !ok {
		panic("missing installer message " + key) // a programming error: every key exists in English
	}
	if len(args) == 0 {
		return text
	}
	return fmt.Sprintf(text, args...)
}

// Terr is T for error messages: the format may wrap an error with %w.
func Terr(key string, args ...any) error {
	lang := language()
	text, ok := messages[lang][key]
	if !ok {
		text = messages[langEnglish][key]
	}
	if text == "" {
		panic("missing installer message " + key)
	}
	return fmt.Errorf(text, args...)
}

// languageForCountry maps an ISO 3166 country code to the installer language: Ukrainian for Ukraine, Russian for
// Russia and nearby countries where Russian is widely used, English everywhere else.
func languageForCountry(country string) string {
	switch strings.ToUpper(strings.TrimSpace(country)) {
	case "UA":
		return langUkrainian
	case "RU", "BY", "KZ", "KG":
		return langRussian
	default:
		return langEnglish
	}
}

// languageForLocale maps an OS locale name ("uk-UA", "ru_RU") to the installer language; used when the country
// cannot be looked up (offline).
func languageForLocale(locale string) string {
	l := strings.ToLower(locale)
	switch {
	case strings.HasPrefix(l, "uk"):
		return langUkrainian
	case strings.HasPrefix(l, "ru"), strings.HasPrefix(l, "be"):
		return langRussian
	default:
		return langEnglish
	}
}

// countryLookups are public services that answer with the country of the caller's IP address. Nothing is sent
// except the request itself.
var countryLookups = []struct {
	url   string
	parse func([]byte) string
}{
	{"https://api.country.is/", func(b []byte) string {
		var r struct {
			Country string `json:"country"`
		}
		if json.Unmarshal(b, &r) != nil {
			return ""
		}
		return r.Country
	}},
	{"https://ipwho.is/?fields=country_code", func(b []byte) string {
		var r struct {
			CountryCode string `json:"country_code"`
		}
		if json.Unmarshal(b, &r) != nil {
			return ""
		}
		return r.CountryCode
	}},
}

// lookupCountry returns the country code of this machine's public IP address, or "" if no service answered in time.
func lookupCountry(timeout time.Duration) string {
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()
	for _, lookup := range countryLookups {
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, lookup.url, nil)
		if err != nil {
			continue
		}
		req.Header.Set("User-Agent", "ForzaOptimizer-Installer/"+version)
		resp, err := http.DefaultClient.Do(req)
		if err != nil {
			continue
		}
		body, err := io.ReadAll(io.LimitReader(resp.Body, 4096))
		resp.Body.Close()
		if err != nil || resp.StatusCode != http.StatusOK {
			continue
		}
		if country := lookup.parse(body); len(country) == 2 {
			return strings.ToUpper(country)
		}
	}
	return ""
}

// detectLanguage picks the language by IP country, falling back to the OS locale when offline.
func detectLanguage() string {
	if country := lookupCountry(2500 * time.Millisecond); country != "" {
		return languageForCountry(country)
	}
	return languageForLocale(systemLocale())
}

var messages = map[string]map[string]string{
	langEnglish: {
		"step.fabric":             "Fabric Loader and the mod",
		"step.fabricProfile":      "Fabric launcher profile",
		"log.fabricLoader":        "Fabric Loader %s installed",
		"log.fabricLoaderPresent": "Fabric Loader is already installed (%s)",
		"log.fabricMod":           "mod placed in %s",
		"log.conflict":            "found %s — the features it also provides are turned off in Forza Optimizer",
		"gui.webview2":            "The installer window needs Microsoft Edge WebView2 Runtime, which is not installed.\n\nYes — open the download page (install it and run the installer again).\nNo — install in the console window instead.\nCancel — exit.",
		"bundle.broken":           "The installer is damaged: %v",
		"bundle.missing":          "bundle.json is missing from the installer: %v",
		"bundle.corrupt":          "bundle.json is damaged: %v",
		"bundle.incomplete":       "bundle.json is incomplete",
		"bundle.fileCorrupt":      "file %s inside the installer is damaged (SHA-1 %s, expected %s)",
		"cli.title":               "Forza Optimizer %s — installer for Minecraft: Java Edition %s",
		"cli.supported":           "Supports the official Minecraft Launcher and Legacy Launcher.",
		"cli.targets":             "Install folders:",
		"cli.notFound":            "Minecraft folder not found (%s).",
		"cli.notFoundYes":         "Minecraft folder not found (%s). Start the launcher once or pass the game folder: %s -dir \"path\"",
		"cli.notFoundHint":        "Official launcher: start it once and run the installer again. Legacy Launcher: copy the path from \"Settings → Minecraft → Game folder\".",
		"cli.askPath":             "Paste the game folder path and press Enter (empty to exit): ",
		"cli.cancelled":           "Installation cancelled.",
		"cli.badPath":             "Invalid path %q: %v",
		"cli.noFolder":            "Folder not found: %s",
		"cli.mkdir":               "Could not create %s: %v",
		"cli.launcherOpen":        "The Minecraft launcher is open (%s). It may overwrite the profile list.",
		"cli.closeLauncher":       "Close the launcher and press Enter… ",
		"cli.launcherStillOpen":   "The Minecraft launcher is still open. Close it and run the installer again.",
		"cli.removing":            "Removing from %s…",
		"cli.removeFailed":        "Removal finished with errors (see above).",
		"cli.removed":             "Forza Optimizer has been removed. Your worlds, settings and regular Minecraft are untouched.",
		"cli.done":                "Done!",
		"cli.official":            "Official launcher: choose the \"%s\" installation and press Play.",
		"cli.legacy":              "Legacy Launcher: restart the launcher and pick \"%s\" in the version list (Java: \"Recommended\").",
		"cli.legacyMissing":       "WARNING: Legacy Launcher will not see the version in %s yet — Minecraft %s could not be downloaded.",
		"cli.uninstallHint":       "Uninstall: %s -uninstall",
		"cli.pressEnter":          "\nPress Enter to close this window...",
		"cli.error":               "ERROR: ",
		"label.official":          "official launcher",
		"label.legacy":            "Legacy Launcher",
		"label.folder":            "Minecraft folder",
		"label.manual":            "chosen folder",
		"note.legacyMissing":      "Legacy Launcher: the game folder from its settings does not exist: %s",
		"step.files":              "Copying Forza Optimizer files",
		"step.vanilla":            "Checking Minecraft %s",
		"step.versionJar":         "Version file for Legacy Launcher",
		"step.profile":            "Official launcher profile",
		"step.config":             "Saving optimization settings",
		"log.target":              "Folder: %s",
		"log.oldMod":              "removed old mod version: %s",
		"log.files":               "files written: %d, already up to date: %d",
		"log.offline":             "skipped (offline mode)",
		"log.vanillaFailed":       "could not download Minecraft %s: %v",
		"log.vanillaPresent":      "Minecraft %s is already installed",
		"log.vanillaCopied":       "Minecraft %s copied from %s",
		"log.versionJarSkip":      "skipped: no Minecraft %s. The official launcher downloads the game itself; for Legacy Launcher run the installer again with internet access.",
		"log.versionJarReady":     "versions/%s/%s.jar is ready",
		"log.profileAdded":        "profile \"%s\" added",
		"log.noProfiles":          "no launcher profile file — Legacy Launcher does not need one",
		"log.retry":               "attempt %d failed: %v — retrying…",
		"log.download":            "Downloading %s",
		"log.configSaved":         "settings saved: %s",
		"err.removeOld":           "could not remove the old version %s: %w",
		"err.removeLib":           "could not remove the old library %s: %w",
		"err.write":               "could not write %s: %w",
		"err.checksum":            "checksum mismatch (SHA-1 %s, expected %s)",
		"err.copyCorrupt":         "copy of %s is damaged (SHA-1 %s, expected %s)",
		"err.versionJson":         "%s is damaged: %w",
		"err.noClientUrl":         "%s has no client.jar link",
		"err.profilesJson":        "the file is not valid JSON, leaving it untouched: %w",
		"err.profilesSection":     "the profiles section is damaged, leaving the file untouched: %w",
		"err.backup":              "could not make a backup: %w",
		"err.noTargets":           "No game folder selected.",
		"err.launcherOpen":        "The Minecraft launcher is open. Close it before installing.",
		"err.busy":                "Another operation is still running.",
		"err.releaseJson":         "GitHub answered with something that is not a release: %v",
		"err.releaseTag":          "the latest release has an unexpected tag %q (expected v1.2.3)",
		"err.releaseNoJar":        "release %s has no mod jar",
		"err.releaseUrl":          "the release file is not on the project's GitHub page: %s",
		"err.releaseSize":         "the release file %s has an unexpected size (%d bytes)",
		"err.updateJar":           "the downloaded file is not the Forza Optimizer mod (%v)",
		"err.updateMismatch":      "the downloaded mod does not match the release: %s says %s %s, expected %s %s",
		"err.updateMinecraft":     "Forza Optimizer %s is for Minecraft %s, this installer is for %s — download the new installer from the release page",
		"err.noUpdate":            "No update is available.",
		"step.update":             "Downloading Forza Optimizer %s",
		"log.updateReady":         "Forza Optimizer %s downloaded and checked",
		"log.shortcut":            "shortcut created: %s",
		"log.shortcutFailed":      "could not create the Forza Optimizer shortcut: %v",
		"note.updateDropped":      "A downloaded update was damaged and has been removed: %v",
		"cli.updateFound":         "New version found: Forza Optimizer %s",
		"cli.upToDate":            "Forza Optimizer %s is the latest version.",
	},
	langUkrainian: {
		"step.fabric":             "Fabric Loader і мод",
		"step.fabricProfile":      "Профіль Fabric у лаунчері",
		"log.fabricLoader":        "Fabric Loader %s встановлено",
		"log.fabricLoaderPresent": "Fabric Loader уже встановлено (%s)",
		"log.fabricMod":           "мод покладено в %s",
		"log.conflict":            "знайдено %s — функції, які він теж робить, у Forza Optimizer вимкнуться",
		"gui.webview2":            "Для вікна інсталятора потрібен Microsoft Edge WebView2 Runtime, а його не встановлено.\n\nТак — відкрити сторінку завантаження (встановіть його й запустіть інсталятор знову).\nНі — встановити в консольному вікні.\nСкасувати — вийти.",
		"bundle.broken":           "Інсталятор пошкоджено: %v",
		"bundle.missing":          "В інсталяторі немає bundle.json: %v",
		"bundle.corrupt":          "bundle.json пошкоджено: %v",
		"bundle.incomplete":       "bundle.json неповний",
		"bundle.fileCorrupt":      "файл %s усередині інсталятора пошкоджено (SHA-1 %s, очікувався %s)",
		"cli.title":               "Forza Optimizer %s — інсталятор для Minecraft: Java Edition %s",
		"cli.supported":           "Підтримуються офіційний лаунчер Minecraft і Legacy Launcher.",
		"cli.targets":             "Теки для встановлення:",
		"cli.notFound":            "Теку Minecraft не знайдено (%s).",
		"cli.notFoundYes":         "Теку Minecraft не знайдено (%s). Запустіть лаунчер хоча б раз або вкажіть теку гри: %s -dir \"шлях\"",
		"cli.notFoundHint":        "Офіційний лаунчер: запустіть його хоча б раз і повторіть. Legacy Launcher: скопіюйте шлях із «Налаштування → Minecraft → Тека гри».",
		"cli.askPath":             "Вставте шлях до теки гри й натисніть Enter (порожньо — вихід): ",
		"cli.cancelled":           "Встановлення скасовано.",
		"cli.badPath":             "Неправильний шлях %q: %v",
		"cli.noFolder":            "Теку не знайдено: %s",
		"cli.mkdir":               "Не вдалося створити %s: %v",
		"cli.launcherOpen":        "Лаунчер Minecraft відкрито (%s). Він може перезаписати список профілів.",
		"cli.closeLauncher":       "Закрийте лаунчер і натисніть Enter… ",
		"cli.launcherStillOpen":   "Лаунчер Minecraft досі відкрито. Закрийте його й запустіть інсталятор знову.",
		"cli.removing":            "Видалення з %s…",
		"cli.removeFailed":        "Видалення завершилося з помилками (див. вище).",
		"cli.removed":             "Forza Optimizer видалено. Ваші світи, налаштування і звичайний Minecraft не зачеплено.",
		"cli.done":                "Готово!",
		"cli.official":            "Офіційний лаунчер: оберіть інсталяцію «%s» і натисніть «Грати».",
		"cli.legacy":              "Legacy Launcher: перезапустіть лаунчер і оберіть у списку версій «%s» (Java: «Рекомендована»).",
		"cli.legacyMissing":       "УВАГА: Legacy Launcher поки не побачить версію в %s — не вдалося завантажити Minecraft %s.",
		"cli.uninstallHint":       "Видалити: %s -uninstall",
		"cli.pressEnter":          "\nНатисніть Enter, щоб закрити вікно...",
		"cli.error":               "ПОМИЛКА: ",
		"label.official":          "офіційний лаунчер",
		"label.legacy":            "Legacy Launcher",
		"label.folder":            "тека Minecraft",
		"label.manual":            "вказана тека",
		"note.legacyMissing":      "Legacy Launcher: теку гри з його налаштувань не знайдено: %s",
		"step.files":              "Копіювання файлів Forza Optimizer",
		"step.vanilla":            "Перевірка Minecraft %s",
		"step.versionJar":         "Файл версії для Legacy Launcher",
		"step.profile":            "Профіль офіційного лаунчера",
		"step.config":             "Збереження налаштувань оптимізації",
		"log.target":              "Тека: %s",
		"log.oldMod":              "видалено стару версію мода: %s",
		"log.files":               "записано файлів: %d, уже актуальних: %d",
		"log.offline":             "пропущено (офлайн-режим)",
		"log.vanillaFailed":       "не вдалося завантажити Minecraft %s: %v",
		"log.vanillaPresent":      "Minecraft %s уже встановлено",
		"log.vanillaCopied":       "Minecraft %s скопійовано з %s",
		"log.versionJarSkip":      "пропущено: немає Minecraft %s. Офіційний лаунчер завантажить гру сам; для Legacy Launcher запустіть інсталятор ще раз з інтернетом.",
		"log.versionJarReady":     "versions/%s/%s.jar готовий",
		"log.profileAdded":        "профіль «%s» додано",
		"log.noProfiles":          "файлу профілів немає — Legacy Launcher він не потрібен",
		"log.retry":               "спроба %d не вдалася: %v — повтор…",
		"log.download":            "Завантаження %s",
		"log.configSaved":         "налаштування збережено: %s",
		"err.removeOld":           "не вдалося видалити стару версію %s: %w",
		"err.removeLib":           "не вдалося видалити стару бібліотеку %s: %w",
		"err.write":               "не вдалося записати %s: %w",
		"err.checksum":            "контрольна сума не збіглася (SHA-1 %s, очікувалась %s)",
		"err.copyCorrupt":         "копію %s пошкоджено (SHA-1 %s, очікувалась %s)",
		"err.versionJson":         "%s пошкоджено: %w",
		"err.noClientUrl":         "у %s немає посилання на client.jar",
		"err.profilesJson":        "файл не є коректним JSON, не чіпаю його: %w",
		"err.profilesSection":     "розділ profiles пошкоджено, не чіпаю файл: %w",
		"err.backup":              "не вдалося зробити резервну копію: %w",
		"err.noTargets":           "Не вибрано жодної теки гри.",
		"err.launcherOpen":        "Лаунчер Minecraft відкрито. Закрийте його перед встановленням.",
		"err.busy":                "Інша операція ще виконується.",
		"err.releaseJson":         "GitHub відповів не описом релізу: %v",
		"err.releaseTag":          "останній реліз має несподіваний тег %q (очікувався v1.2.3)",
		"err.releaseNoJar":        "у релізі %s немає jar-файлу мода",
		"err.releaseUrl":          "файл релізу лежить не на сторінці проєкту на GitHub: %s",
		"err.releaseSize":         "файл релізу %s має несподіваний розмір (%d байт)",
		"err.updateJar":           "завантажений файл не є модом Forza Optimizer (%v)",
		"err.updateMismatch":      "завантажений мод не відповідає релізу: у %s вказано %s %s, очікувалося %s %s",
		"err.updateMinecraft":     "Forza Optimizer %s — для Minecraft %s, а цей інсталятор — для %s. Завантажте новий інсталятор зі сторінки релізу",
		"err.noUpdate":            "Оновлень немає.",
		"step.update":             "Завантаження Forza Optimizer %s",
		"log.updateReady":         "Forza Optimizer %s завантажено й перевірено",
		"log.shortcut":            "створено ярлик: %s",
		"log.shortcutFailed":      "не вдалося створити ярлик Forza Optimizer: %v",
		"note.updateDropped":      "Завантажене оновлення було пошкоджене, його видалено: %v",
		"cli.updateFound":         "Знайдено нову версію: Forza Optimizer %s",
		"cli.upToDate":            "Forza Optimizer %s — найновіша версія.",
	},
	langRussian: {
		"step.fabric":             "Fabric Loader и мод",
		"step.fabricProfile":      "Профиль Fabric в лаунчере",
		"log.fabricLoader":        "Fabric Loader %s установлен",
		"log.fabricLoaderPresent": "Fabric Loader уже установлен (%s)",
		"log.fabricMod":           "мод положен в %s",
		"log.conflict":            "найден %s — функции, которые он тоже делает, в Forza Optimizer выключатся",
		"gui.webview2":            "Для окна установщика нужен Microsoft Edge WebView2 Runtime, а он не установлен.\n\nДа — открыть страницу загрузки (установите его и запустите установщик снова).\nНет — установить в консольном окне.\nОтмена — выйти.",
		"bundle.broken":           "Установщик повреждён: %v",
		"bundle.missing":          "В установщике нет bundle.json: %v",
		"bundle.corrupt":          "bundle.json повреждён: %v",
		"bundle.incomplete":       "bundle.json неполный",
		"bundle.fileCorrupt":      "файл %s внутри установщика повреждён (SHA-1 %s, ожидался %s)",
		"cli.title":               "Forza Optimizer %s — установщик для Minecraft: Java Edition %s",
		"cli.supported":           "Поддерживаются официальный лаунчер Minecraft и Legacy Launcher.",
		"cli.targets":             "Папки для установки:",
		"cli.notFound":            "Папка Minecraft не найдена (%s).",
		"cli.notFoundYes":         "Папка Minecraft не найдена (%s). Запустите лаунчер хотя бы раз или укажите папку игры: %s -dir \"путь\"",
		"cli.notFoundHint":        "Официальный лаунчер: запустите его хотя бы раз и повторите. Legacy Launcher: скопируйте путь из «Настройки → Minecraft → Папка игры».",
		"cli.askPath":             "Вставьте путь к папке игры и нажмите Enter (пусто — выход): ",
		"cli.cancelled":           "Установка отменена.",
		"cli.badPath":             "Неверный путь %q: %v",
		"cli.noFolder":            "Папка не найдена: %s",
		"cli.mkdir":               "Не удалось создать %s: %v",
		"cli.launcherOpen":        "Лаунчер Minecraft открыт (%s). Он может перезаписать список профилей.",
		"cli.closeLauncher":       "Закройте лаунчер и нажмите Enter… ",
		"cli.launcherStillOpen":   "Лаунчер Minecraft всё ещё открыт. Закройте его и запустите установщик снова.",
		"cli.removing":            "Удаление из %s…",
		"cli.removeFailed":        "Удаление завершилось с ошибками (см. выше).",
		"cli.removed":             "Forza Optimizer удалён. Ваши миры, настройки и обычный Minecraft не затронуты.",
		"cli.done":                "Готово!",
		"cli.official":            "Официальный лаунчер: выберите установку «%s» и нажмите «Играть».",
		"cli.legacy":              "Legacy Launcher: перезапустите лаунчер и выберите в списке версий «%s» (Java: «Рекомендуемая»).",
		"cli.legacyMissing":       "ВНИМАНИЕ: Legacy Launcher пока не увидит версию в %s — не удалось скачать Minecraft %s.",
		"cli.uninstallHint":       "Удалить: %s -uninstall",
		"cli.pressEnter":          "\nНажмите Enter, чтобы закрыть окно...",
		"cli.error":               "ОШИБКА: ",
		"label.official":          "официальный лаунчер",
		"label.legacy":            "Legacy Launcher",
		"label.folder":            "папка Minecraft",
		"label.manual":            "указанная папка",
		"note.legacyMissing":      "Legacy Launcher: папка игры из его настроек не найдена: %s",
		"step.files":              "Копирование файлов Forza Optimizer",
		"step.vanilla":            "Проверка Minecraft %s",
		"step.versionJar":         "Файл версии для Legacy Launcher",
		"step.profile":            "Профиль официального лаунчера",
		"step.config":             "Сохранение настроек оптимизации",
		"log.target":              "Папка: %s",
		"log.oldMod":              "удалена старая версия мода: %s",
		"log.files":               "записано файлов: %d, уже актуальных: %d",
		"log.offline":             "пропущено (офлайн-режим)",
		"log.vanillaFailed":       "не удалось скачать Minecraft %s: %v",
		"log.vanillaPresent":      "Minecraft %s уже установлен",
		"log.vanillaCopied":       "Minecraft %s скопирован из %s",
		"log.versionJarSkip":      "пропущено: нет Minecraft %s. Официальный лаунчер скачает игру сам; для Legacy Launcher запустите установщик ещё раз с интернетом.",
		"log.versionJarReady":     "versions/%s/%s.jar готов",
		"log.profileAdded":        "профиль «%s» добавлен",
		"log.noProfiles":          "файла профилей нет — Legacy Launcher он не нужен",
		"log.retry":               "попытка %d не удалась: %v — повтор…",
		"log.download":            "Загрузка %s",
		"log.configSaved":         "настройки сохранены: %s",
		"err.removeOld":           "не удалось удалить старую версию %s: %w",
		"err.removeLib":           "не удалось удалить старую библиотеку %s: %w",
		"err.write":               "не удалось записать %s: %w",
		"err.checksum":            "контрольная сумма не совпала (SHA-1 %s, ожидалась %s)",
		"err.copyCorrupt":         "копия %s повреждена (SHA-1 %s, ожидалась %s)",
		"err.versionJson":         "%s повреждён: %w",
		"err.noClientUrl":         "в %s нет ссылки на client.jar",
		"err.profilesJson":        "файл не является корректным JSON, не трогаю его: %w",
		"err.profilesSection":     "раздел profiles повреждён, не трогаю файл: %w",
		"err.backup":              "не удалось сделать резервную копию: %w",
		"err.noTargets":           "Не выбрана ни одна папка игры.",
		"err.launcherOpen":        "Лаунчер Minecraft открыт. Закройте его перед установкой.",
		"err.busy":                "Другая операция ещё выполняется.",
		"err.releaseJson":         "GitHub ответил не описанием релиза: %v",
		"err.releaseTag":          "у последнего релиза неожиданный тег %q (ожидался v1.2.3)",
		"err.releaseNoJar":        "в релизе %s нет jar-файла мода",
		"err.releaseUrl":          "файл релиза лежит не на странице проекта на GitHub: %s",
		"err.releaseSize":         "у файла релиза %s неожиданный размер (%d байт)",
		"err.updateJar":           "скачанный файл — не мод Forza Optimizer (%v)",
		"err.updateMismatch":      "скачанный мод не соответствует релизу: в %s указано %s %s, ожидалось %s %s",
		"err.updateMinecraft":     "Forza Optimizer %s — для Minecraft %s, а этот установщик — для %s. Скачайте новый установщик со страницы релиза",
		"err.noUpdate":            "Обновлений нет.",
		"step.update":             "Загрузка Forza Optimizer %s",
		"log.updateReady":         "Forza Optimizer %s скачан и проверен",
		"log.shortcut":            "создан ярлык: %s",
		"log.shortcutFailed":      "не удалось создать ярлык Forza Optimizer: %v",
		"note.updateDropped":      "Скачанное обновление было повреждено и удалено: %v",
		"cli.updateFound":         "Найдена новая версия: Forza Optimizer %s",
		"cli.upToDate":            "Forza Optimizer %s — последняя версия.",
	},
}
