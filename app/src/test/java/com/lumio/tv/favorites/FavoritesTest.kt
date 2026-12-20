package com.lumio.tv.favorites

import com.lumio.tv.data.ChannelEntity
import com.lumio.tv.data.MovieEntity
import com.lumio.tv.data.SeriesEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesTest {

    @Test
    fun channelSurvivesTheRoundTrip() {
        val channel = ChannelEntity("12", 1001, "TF1", "http://logo/tf1.png", 1, 4, "http://srv/{lumio-user}/{lumio-pass}/1001")
        val favorite = Favorites.of(channel, "FR ★ TNT")
        assertEquals("channel:1001", favorite.key)
        // La position dans la catégorie n'a pas de sens dans « Favoris » (ordre d'ajout).
        assertEquals(channel.copy(position = 0), favorite.toChannel())
    }

    @Test
    fun movieAndSeriesSurviveTheRoundTrip() {
        val movie = MovieEntity("7", 55, "Nomadland", null, "", "mkv", 3, "http://srv/movie/{lumio-user}/{lumio-pass}/55.mkv")
        assertEquals(movie.copy(position = 0), Favorites.of(movie, "Drame").toMovie())
        val series = SeriesEntity("9", 77, "Braquo", "http://cover", "", 2)
        assertEquals(series.copy(position = 0), Favorites.of(series).toSeries())
        assertEquals("series:77", Favorites.of(series).key)
    }
}
