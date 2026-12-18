package com.example.meetingai.data

data class Item(
    val id: Int,
    val text: String,
    val quote: String,
    val verified: Boolean,
    val owner: String?,
    val due: String?,
    val done: Boolean,
)

data class Meeting(
    val id: Int,
    val title: String,
    val summary: String,
    val decisions: List<Item>,
    val tasks: List<Item>,
    val transcript: String,
    val report: String,
)

data class Summary(val id: Int, val title: String, val date: String)
