package com.audiosend.receiver.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.audiosend.receiver.core.ServerInfo
import com.audiosend.receiver.databinding.ItemServerBinding

class ServerListAdapter(
    private val onServerClick: (ServerInfo) -> Unit
) : ListAdapter<ServerInfo, ServerListAdapter.ServerViewHolder>(ServerDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ServerViewHolder {
        val binding = ItemServerBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ServerViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ServerViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ServerViewHolder(
        private val binding: ItemServerBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(server: ServerInfo) {
            binding.serverName.text = server.serverName
            binding.serverIp.text = "${server.serverIp}:${server.audioPort}"

            binding.root.setOnClickListener {
                onServerClick(server)
            }
        }
    }

    private class ServerDiffCallback : DiffUtil.ItemCallback<ServerInfo>() {
        override fun areItemsTheSame(oldItem: ServerInfo, newItem: ServerInfo): Boolean {
            return oldItem.serverIp == newItem.serverIp
        }

        override fun areContentsTheSame(oldItem: ServerInfo, newItem: ServerInfo): Boolean {
            return oldItem == newItem
        }
    }
}
