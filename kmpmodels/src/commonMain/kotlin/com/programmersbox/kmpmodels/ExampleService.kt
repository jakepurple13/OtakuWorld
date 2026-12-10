package com.programmersbox.kmpmodels

class ExampleService(private val sourceType: String = "manga") : KmpApiService {
    override val baseUrl: String
        get() = "https://example.com/"

    override suspend fun recent(page: Int): List<KmpItemModel> = listOf(
        KmpItemModel(
            title = "Example",
            description = "Example",
            url = "https://example.com/",
            imageUrl = "https://picsum.photos/200/300",
            source = this
        )
    )

    override suspend fun itemInfo(model: KmpItemModel): KmpInfoModel {
        return KmpInfoModel(
            title = "Example",
            description = "Example",
            url = "https://example.com/",
            imageUrl = "https://picsum.photos/200/300",
            chapters = buildList {
                repeat(10) {
                    add(
                        KmpChapterModel(
                            name = "Example $it",
                            url = "https://example$it.com/",
                            uploaded = "Example",
                            sourceUrl = "https://example.com/",
                            source = this@ExampleService
                        )
                    )
                }
            }.reversed(),
            source = this,
            genres = listOf("Example"),
            alternativeNames = listOf("Example"),
        )
    }

    override suspend fun chapterInfo(chapterModel: KmpChapterModel): List<KmpStorage> {
        when (sourceType) {
            "anime" -> return listOf(
                KmpStorage(
                    source = chapterModel.url,
                    link = EXAMPLE_VIDEO_URI,
                    filename = "Episode",
                    sub = "Example",
                    quality = "Example",
                )
            )

            "novel" -> return listOf(
                KmpStorage(
                    source = chapterModel.url,
                    link = EXAMPLE_NOVEL_TEXT,
                    filename = "Chapter",
                    sub = "Example",
                    quality = "Example",
                )
            )
        }
        return listOf(
            KmpStorage(
                source = chapterModel.url,
                link = "https://picsum.photos/200/300",
                filename = "Page 1",
                sub = "Example",
                quality = "Example",
            ),
            KmpStorage(
                source = chapterModel.url,
                link = "https://picsum.photos/200/300",
                filename = "Page 2",
                sub = "Example",
                quality = "Example",
            ),
            KmpStorage(
                source = chapterModel.url,
                link = "https://picsum.photos/200/300",
                filename = "Page 3",
                sub = "Example",
                quality = "Example",
            )
        )
    }

    companion object {
        const val EXAMPLE_VIDEO_URI = "asset:///example_video.mp4"

        val EXAMPLE_NOVEL_TEXT: String = listOf(
            "The lighthouse keeper woke before the sun, as she always did, and found the sea unusually quiet.",
            "\"No gulls this morning,\" she said to the empty kitchen. The kettle answered with a low whistle.",
            "By the time the tea was poured, a small boat had drifted close to the rocks, carrying a stranger, a lantern & a crate of unlabeled jars.",
            "\"I was told this was the last light before the edge of the map,\" he called up. She laughed, because the map ended a mile back.",
            "They shared the tea, and the stranger left the jars behind. Each one, when opened, held a different morning.",
        ).joinToString("\n\n")

        fun getSourceInformation(sourceType: String = "manga") = KmpSourceInformation(
            name = "Example",
            packageName = "com.example",
            apiService = ExampleService(sourceType),
            icon = null,
            catalog = null
        )
    }
}