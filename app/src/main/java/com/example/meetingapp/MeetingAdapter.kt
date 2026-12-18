package com.example.meetingai.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import com.example.meetingai.data.Summary
import com.example.meetingai.databinding.ItemMeetingBinding

class MeetingAdapter : BaseAdapter() {
    private var meetings: List<Summary> = emptyList()

    fun update(values: List<Summary>) {
        meetings = values
        notifyDataSetChanged()
    }

    override fun getCount() = meetings.size
    override fun getItem(position: Int): Summary = meetings[position]
    override fun getItemId(position: Int) = meetings[position].id.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val binding = if (convertView == null) {
            ItemMeetingBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        } else {
            ItemMeetingBinding.bind(convertView)
        }
        binding.meetingTitle.text = meetings[position].title
        binding.meetingDate.text = meetings[position].date
        return binding.root
    }
}
