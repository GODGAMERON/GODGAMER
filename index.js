
const TelegramBot = require('node-telegram-bot-api');

console.log('Bot Initialization Started...');

// =====================================
// ENVIRONMENT CONFIGURATION
// =====================================

const token = process.env.BOT_TOKEN;

if (!token) {
    console.error('CRITICAL: BOT_TOKEN is missing!');
    process.exit(1);
}

// =====================================
// SMM PANEL CONFIGURATION
// =====================================

const ACTIVE_PANEL = {
    name: 'SMMILITE',
    url: 'https://smmlite.com/api/v2',
    key: process.env.SMM_API_KEY || process.env.API_KEY,
    service: '6855'
};

if (!ACTIVE_PANEL.key) {
    console.error('CRITICAL: SMM API KEY is missing!');
    process.exit(1);
}

// =====================================
// QUANTITY ROTATION
// =====================================

// Har new post par agli quantity select hogi.
const QUANTITIES = [180, 300, 500];

let quantityIndex = 0;

function getNextQuantity() {
    return QUANTITIES[quantityIndex];
}

function moveToNextQuantity() {
    quantityIndex = (quantityIndex + 1) % QUANTITIES.length;
}

// =====================================
// TELEGRAM BOT
// =====================================

const bot = new TelegramBot(token, {
    polling: true
});

console.log('Bot Started Successfully and Polling...');

// =====================================
// ALLOWED CHANNELS
// =====================================

const CHANNELS = [
    '@TRICKVIP',
    '@RAIIBHAII0009',
    '@LIONMODEON',
    '@VIPGODGAMER',
    '@DMKING100X',
    '@Raja_Game_bunny'
].map(channel => channel.toLowerCase());

// =====================================
// DUPLICATE POST PROTECTION
// =====================================

const processedLogs = new Set();

function isDuplicate(key) {
    return processedLogs.has(key);
}

function saveProcessed(key) {
    processedLogs.add(key);

    // Memory protection
    if (processedLogs.size > 5000) {
        const firstKey = processedLogs.values().next().value;
        processedLogs.delete(firstKey);
    }
}

// =====================================
// SEND ORDER TO SMM PANEL
// =====================================

async function sendOrder(link, quantity) {

    try {

        console.log('-----------------------------');
        console.log('Panel:', ACTIVE_PANEL.name);
        console.log('Link:', link);
        console.log('Quantity:', quantity);

        const params = new URLSearchParams();

        params.append('key', ACTIVE_PANEL.key);
        params.append('action', 'add');
        params.append('service', ACTIVE_PANEL.service);
        params.append('link', link);
        params.append('quantity', quantity.toString());

        const response = await fetch(ACTIVE_PANEL.url, {
            method: 'POST',
            headers: {
                'Content-Type': 'application/x-www-form-urlencoded'
            },
            body: params.toString()
        });

        const responseText = await response.text();

        console.log('Panel Response:', responseText);

        if (!response.ok) {
            console.error('HTTP Error:', response.status);
            return false;
        }

        let data;

        try {
            data = JSON.parse(responseText);
        } catch (error) {
            console.error('Invalid JSON response from panel.');
            return false;
        }

        if (data && data.order) {

            console.log('ORDER SUCCESS!');
            console.log('Order ID:', data.order);
            console.log('Quantity:', quantity);

            return true;

        }

        if (data && data.error) {

            console.error('PANEL ERROR:', data.error);
            return false;

        }

        console.error('Unknown panel response.');

        return false;

    } catch (error) {

        console.error('Panel Connection Error:', error.message);

        return false;
    }
}

// =====================================
// PROCESS NEW CHANNEL POST
// =====================================

async function processChannelPost(msg) {

    try {

        const username =
            msg.chat?.username ||
            msg.sender_chat?.username;

        const messageId = msg.message_id;

        if (!username || !messageId) {
            console.log('Post skipped: Public username unavailable.');
            return;
        }

        const cleanUsername = username.replace('@', '');

        const channelUsername = '@' + cleanUsername;

        // Channel authorization
        const isAllowed = CHANNELS.includes(
            channelUsername.toLowerCase()
        );

        if (!isAllowed) {
            console.log('Unauthorized channel:', channelUsername);
            return;
        }

        // Unique post identification
        const uniqueKey =
            cleanUsername.toLowerCase() + '_' + messageId;

        if (isDuplicate(uniqueKey)) {

            console.log('Duplicate Post Skipped:', uniqueKey);
            return;
        }

        // Mark post before sending to prevent duplicate processing.
        saveProcessed(uniqueKey);

        // Create Telegram post link
        const link =
            'https://t.me/' + cleanUsername + '/' + messageId;

        console.log('=============================');
        console.log('NEW POST DETECTED');
        console.log('Channel:', channelUsername);
        console.log('Post Link:', link);

        // Select next quantity
        const quantity = getNextQuantity();

        console.log('Selected Quantity:', quantity);

        // Place exactly ONE order
        const success = await sendOrder(link, quantity);

        if (success) {

            // Advance sequence only after successful order
            moveToNextQuantity();

            console.log('ORDER COMPLETED SUCCESSFULLY');
            console.log('Next Quantity:', getNextQuantity());

        } else {

            console.log('ORDER FAILED');
            console.log(
                'Quantity sequence will remain:',
                quantity
            );

        }

        console.log('=============================');

    } catch (error) {

        console.error('Post Processing Error:', error.message);

    }
}

// =====================================
// SERIAL POST PROCESSING QUEUE
// =====================================

// Posts are processed one by one to avoid
// quantity sequence conflicts.

let postQueue = Promise.resolve();

bot.on('channel_post', (msg) => {

    postQueue = postQueue
        .then(() => processChannelPost(msg))
        .catch(error => {
            console.error('Queue Error:', error.message);
        });

});

// =====================================
// TELEGRAM ERROR HANDLING
// =====================================

bot.on('polling_error', (error) => {

    console.error('Telegram Polling Error:', error.message);

    if (error.response?.body) {
        console.error('Telegram Response:', error.response.body);
    }

});

bot.on('error', (error) => {

    console.error('Telegram Bot Error:', error.message);

});

// =====================================
// PROCESS ERROR HANDLING
// =====================================

process.on('unhandledRejection', (error) => {
    console.error('Unhandled Rejection:', error);
});

process.on('uncaughtException', (error) => {
    console.error('Uncaught Exception:', error);
});

console.log('Quantity Rotation System Ready!');
console.log('Quantities:', QUANTITIES.join(' -> '));
console.log('Active Panel:', ACTIVE_PANEL.name);
console.log('Service ID:', ACTIVE_PANEL.service);
