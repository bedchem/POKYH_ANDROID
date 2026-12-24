package dev.plattnericus.pokyh.ui.clean

import dev.plattnericus.pokyh.ui.pixel.PixelSprite

/** The clean drawing of each scene the app shows: the counterpart of [dev.plattnericus.pokyh.ui.pixel.stateScene]. */
internal fun cleanScene(sprite: PixelSprite): Drawing = when (sprite) {
    PixelSprite.Unplugged -> UNPLUGGED
    PixelSprite.Search -> SEARCH
    PixelSprite.Lock -> LOCK
    PixelSprite.Empty -> EMPTY
    PixelSprite.Holiday -> HOLIDAY
    PixelSprite.Sun -> DAY_SUN
    PixelSprite.Cancelled -> CANCELLED
    PixelSprite.Event -> EVENT
    PixelSprite.Swap -> SWAP
    PixelSprite.Chat -> CHAT
    PixelSprite.Mail -> MAIL
    PixelSprite.Excused -> EXCUSED
    PixelSprite.Bell -> BELL
    PixelSprite.Winter -> WINTER
    PixelSprite.Spring -> SPRING
    PixelSprite.Autumn -> AUTUMN
    PixelSprite.Coffee -> COFFEE
}
