// The settings panel's texts: English in the panel itself, German here, by their English text.
// The panel follows the language of the Stream Dock software; every other language gets
// English. (The SDK's own way, $local in index.js, needs a file per language of the software
// and can't handle entries that aren't texts, such as the account names.)
const GERMAN_TEXTS = {
    "Display": "Anzeige",
    "Combined (session + week + credit rings)": "Kombiniert (Ringe für Sitzung, Woche und Guthaben)",
    "5h session (with countdown)": "5-h-Sitzung (mit Countdown)",
    "Week": "Woche",
    "Credit": "Guthaben",
    "Account": "Konto",
    "Active account": "Aktives Konto",
    "active now": "gerade aktiv",
    "removed": "entfernt",
    "Title": "Titel",
    "Show account name as title": "Kontoname als Titel anzeigen",
    "Flash": "Blinken",
    "Flash when usage reaches threshold": "Ab dem Schwellwert blinken",
    "Flash threshold (%)": "Schwellwert (%)",
};

let german = false;

// A text of the panel in the chosen language.
function text(english) {
    return german ? GERMAN_TEXTS[english] ?? english : english;
}

// Chooses the language ("de", "en", "zh_CN", ...) and translates what's on the panel.
function translatePanel(panel, language) {
    german = /^de\b|^de_/i.test(language ?? "");
    document.documentElement.lang = german ? "de" : "en";
    const walker = document.createTreeWalker(panel, NodeFilter.SHOW_TEXT);
    while (walker.nextNode()) {
        const node = walker.currentNode;
        if (node.data.trim()) node.data = text(node.data.trim());
    }
}
