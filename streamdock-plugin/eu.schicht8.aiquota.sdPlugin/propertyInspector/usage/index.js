/// <reference path="../utils/common.js" />
/// <reference path="../utils/action.js" />
/// <reference path="./texts.js" />

// Settings panel for the AIQuota action: picks which display style and which account this
// key shows, whether the account's name is its title, and whether and from which percentage
// it flashes. The choices are saved as the key's "style", "account" (plus "accountName", to
// name a removed account), "showAccountTitle", "flashEnabled" and "flashThreshold" settings
// (via the $settings proxy from utils/action.js), which plugin/index.js receives via
// didReceiveSettings and applies right away.

const DEFAULT_FLASH_THRESHOLD = 90;

const $local = false, $back = false, $dom = {
    main: $('.sdpi-wrapper'),
    style: $('#style'),
    account: $('#account'),
    showAccountTitle: $('#showAccountTitle'),
    flashEnabled: $('#flashEnabled'),
    flashThreshold: $('#flashThreshold'),
};

// Called by the host app with, among others, its language. Wrapped, since utils/action.js is
// the SDK's and keeps the language to itself. The panel is translated before the connection
// is opened, i.e. before any settings or account names arrive.
const connectToHost = connectElgatoStreamDeckSocket;
connectElgatoStreamDeckSocket = function (port, uuid, event, app, info) {
    let language;
    try {
        language = JSON.parse(app)?.application?.language;
    } catch {
        // Not told the language: English.
    }
    translatePanel($dom.main, language);
    return connectToHost(port, uuid, event, app, info);
};

// A whole number from 1 to 100, or null.
function parseThreshold(value) {
    const number = Number(value);
    return Number.isInteger(number) && number >= 1 && number <= 100 ? number : null;
}

// The accounts from AIQuota ([{ key, name, title, active }]), once the plugin has fetched
// them; null until then, or while AIQuota isn't reachable.
let accounts = null;

// Fills the account dropdown: "Active account", then every saved account. The key's own
// account is always listed - as "(removed)" when AIQuota no longer has it, or by its saved
// name while the list isn't known.
function renderAccounts(settings) {
    const selected = settings.account ?? '';
    const options = [{ value: '', label: text('Active account') }];
    for (const account of accounts ?? []) {
        options.push({ value: account.key, label: account.name + (account.active ? ` (${text('active now')})` : '') });
    }
    if (selected && !options.some(o => o.value === selected)) {
        const name = settings.accountName || text('Account');
        options.push({ value: selected, label: accounts ? `${name} (${text('removed')})` : name });
    }

    $dom.account.innerHTML = '';
    for (const { value, label } of options) {
        const option = document.createElement('option');
        option.value = value;
        option.textContent = label;
        $dom.account.appendChild(option);
    }
    $dom.account.value = selected;
}

const $propEvent = {
    didReceiveSettings({ settings }) {
        // Keys placed before flashing existed have no flash settings: on, at 90%.
        const enabled = settings.flashEnabled ?? true;
        $dom.style.value = settings.style || 'combined';
        renderAccounts(settings);
        $dom.showAccountTitle.checked = settings.showAccountTitle ?? false;
        $websocket.sendToPlugin({ request: 'accounts' });
        $dom.flashEnabled.checked = enabled;
        $dom.flashThreshold.value = parseThreshold(settings.flashThreshold) ?? DEFAULT_FLASH_THRESHOLD;
        $dom.flashThreshold.disabled = !enabled;
    },
    // The plugin's answer to the request above.
    sendToPropertyInspector(payload) {
        if (!payload || !('accounts' in payload)) return;
        accounts = payload.accounts;
        renderAccounts($settings ?? {});
    },
};

$dom.style.on('change', () => {
    $settings.style = $dom.style.value;
});

$dom.account.on('change', () => {
    const account = accounts?.find(a => a.key === $dom.account.value);
    $settings.accountName = account?.title ?? '';
    $settings.account = $dom.account.value;
});

$dom.showAccountTitle.on('change', () => {
    $settings.showAccountTitle = $dom.showAccountTitle.checked;
});

$dom.flashEnabled.on('change', () => {
    $dom.flashThreshold.disabled = !$dom.flashEnabled.checked;
    $settings.flashEnabled = $dom.flashEnabled.checked;
});

// Saved shortly after typing stops (so typing "95" doesn't briefly save 9%), and right
// away on leaving the field or using its arrows. Invalid entries aren't saved; on leaving
// the field they're put back to the last saved value.
let thresholdTimer = null;
function saveThreshold() {
    clearTimeout(thresholdTimer);
    const threshold = parseThreshold($dom.flashThreshold.value);
    if (threshold !== null && threshold !== $settings.flashThreshold) $settings.flashThreshold = threshold;
}
$dom.flashThreshold.on('input', () => {
    clearTimeout(thresholdTimer);
    thresholdTimer = setTimeout(saveThreshold, 700);
});
$dom.flashThreshold.on('change', () => {
    saveThreshold();
    $dom.flashThreshold.value = parseThreshold($dom.flashThreshold.value)
        ?? parseThreshold($settings.flashThreshold)
        ?? DEFAULT_FLASH_THRESHOLD;
});
