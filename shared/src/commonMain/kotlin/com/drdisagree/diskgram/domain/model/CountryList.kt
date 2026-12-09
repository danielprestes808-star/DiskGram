package com.drdisagree.diskgram.domain.model

data class CountryList(
    val countries: List<Country>,
    val detected: Country?
)
