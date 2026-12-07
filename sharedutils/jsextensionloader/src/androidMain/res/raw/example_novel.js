// name: Example Novel
// version: 1.0.0
// author: OtakuWorld
// description: Bundled example JS extension with synthetic in-memory data, mirroring ExampleService.

function getPopularRequest(page) {
    return { url: "https://example.com/", headers: {} };
}

function getPopularParse(page, responseBody) {
    return [
        { title: "Example Item", url: "https://example.com/item", imageUrl: null }
    ];
}

function getLatestRequest(page) {
    return { url: "https://example.com/", headers: {} };
}

function getLatestParse(page, responseBody) {
    return [
        { title: "Example Item", url: "https://example.com/item", imageUrl: null }
    ];
}

function searchRequest(query, page) {
    return { url: "https://example.com/", headers: {} };
}

function searchParse(query, page, responseBody) {
    return [
        { title: "Example Item", url: "https://example.com/item", imageUrl: null }
    ];
}

function getDetailRequest(url) {
    return { url: url, headers: {} };
}

function getDetailParse(url, responseBody) {
    return {
        title: "Example Item",
        url: url,
        imageUrl: null,
        description: "An example item.",
        genres: [],
        chapters: [
            { name: "Chapter 1", url: "https://picsum.photos/200/300", uploaded: null }
        ]
    };
}

function getContentRequest(url) {
    return { url: url, headers: {} };
}

function getContentParse(url, responseBody) {
    return { urls: [ "The lighthouse keeper woke before the sun, as she always did, and found the sea unusually quiet.\n\n\"No gulls this morning,\" she said to the empty kitchen. The kettle answered with a low whistle.\n\nBy the time the tea was poured, a small boat had drifted close to the rocks, carrying a stranger, a lantern & a crate of unlabeled jars.\n\n\"I was told this was the last light before the edge of the map,\" he called up. She laughed, because the map ended a mile back.\n\nThey shared the tea, and the stranger left the jars behind. Each one, when opened, held a different morning." ], headers: {} };
}
