package com.example.bluetoothchat;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.IOException;
import java.util.List;

public class MessageAdapter extends RecyclerView.Adapter<MessageAdapter.MessageViewHolder> {

    private List<Message> messageList;

    public interface OnMessageLongClickListener {
        void onMessageLongClick(Message message, int position);
    }
    
    private OnMessageLongClickListener longClickListener;
    
    public void setOnMessageLongClickListener(OnMessageLongClickListener listener) {
        this.longClickListener = listener;
    }

    public MessageAdapter(List<Message> messageList) {
        this.messageList = messageList;
    }

    @NonNull
    @Override
    public MessageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_message, parent, false);
        return new MessageViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position) {
        Message msg = messageList.get(position);
        holder.tvMessage.setVisibility(View.GONE);
        holder.ivPhoto.setVisibility(View.GONE);
        holder.btnPlayAudio.setVisibility(View.GONE);
        holder.btnOpenFile.setVisibility(View.GONE);
        holder.tvSenderName.setVisibility(View.GONE);
        holder.tvStatus.setVisibility(View.GONE);

        if (!msg.isSent()) {
            holder.tvSenderName.setVisibility(View.VISIBLE);
            holder.tvSenderName.setText(msg.getSenderName() != null ? msg.getSenderName() : "Unknown");
        }

        if ("TEXT".equals(msg.getMsgType())) {
            holder.tvMessage.setVisibility(View.VISIBLE);
            holder.tvMessage.setText(msg.getText());
        } else if ("IMAGE".equals(msg.getMsgType())) {
            holder.ivPhoto.setVisibility(View.VISIBLE);
            if (msg.getFilePath() != null) {
                Bitmap bitmap = BitmapFactory.decodeFile(msg.getFilePath());
                holder.ivPhoto.setImageBitmap(bitmap);
                holder.ivPhoto.setOnClickListener(v -> {
                    try {
                        File file = new File(msg.getFilePath());
                        Uri uri = FileProvider.getUriForFile(v.getContext(), v.getContext().getApplicationContext().getPackageName() + ".provider", file);
                        Intent intent = new Intent(Intent.ACTION_VIEW);
                        intent.setDataAndType(uri, "image/*");
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        v.getContext().startActivity(intent);
                    } catch (Exception e) {}
                });
            }
        } else if ("AUDIO".equals(msg.getMsgType())) {
            holder.btnPlayAudio.setVisibility(View.VISIBLE);
            holder.btnPlayAudio.setOnClickListener(v -> {
                if (msg.getFilePath() != null) {
                    MediaPlayer mp = new MediaPlayer();
                    try {
                        mp.setDataSource(msg.getFilePath());
                        mp.prepare();
                        mp.start();
                        Toast.makeText(v.getContext(), "Playing Voice Note...", Toast.LENGTH_SHORT).show();
                    } catch (IOException e) {
                        e.printStackTrace();
                    }
                }
            });
        } else if ("FILE".equals(msg.getMsgType())) {
            holder.btnOpenFile.setVisibility(View.VISIBLE);
            holder.btnOpenFile.setText(msg.getFileName() != null ? msg.getFileName() : "Open File");
            holder.btnOpenFile.setOnClickListener(v -> {
                if (msg.getFilePath() != null) {
                    try {
                        File file = new File(msg.getFilePath());
                        Uri uri = FileProvider.getUriForFile(v.getContext(), v.getContext().getApplicationContext().getPackageName() + ".provider", file);
                        
                        String mimeType = "*/*";
                        String extension = android.webkit.MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(file).toString());
                        if (extension != null && !extension.isEmpty()) {
                            mimeType = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.toLowerCase());
                            if (mimeType == null) mimeType = "*/*";
                        }
                        
                        Intent intent = new Intent(Intent.ACTION_VIEW);
                        intent.setDataAndType(uri, mimeType);
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        v.getContext().startActivity(Intent.createChooser(intent, "Open file with..."));
                    } catch (Exception e) {
                        Toast.makeText(v.getContext(), "Error opening file.", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        if (msg.isSent()) {
            holder.layout.setGravity(Gravity.END);
            holder.innerBubble.setBackgroundResource(R.drawable.bg_message_sent);
            holder.tvStatus.setVisibility(View.VISIBLE);
            holder.tvStatus.setText(msg.getStatus() == 1 ? "✓✓" : "✓");
        } else {
            holder.layout.setGravity(Gravity.START);
            holder.innerBubble.setBackgroundResource(R.drawable.bg_message_recv);
        }
        
        holder.innerBubble.setOnLongClickListener(v -> {
            if (longClickListener != null) {
                longClickListener.onMessageLongClick(msg, position);
            }
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return messageList.size();
    }

    static class MessageViewHolder extends RecyclerView.ViewHolder {
        TextView tvMessage, tvSenderName, tvStatus;
        ImageView ivPhoto;
        Button btnPlayAudio;
        Button btnOpenFile;
        LinearLayout layout;
        LinearLayout innerBubble;
        public MessageViewHolder(@NonNull View itemView) {
            super(itemView);
            tvMessage = itemView.findViewById(R.id.tvMessage);
            ivPhoto = itemView.findViewById(R.id.ivPhoto);
            btnPlayAudio = itemView.findViewById(R.id.btnPlayAudio);
            btnOpenFile = itemView.findViewById(R.id.btnOpenFile);
            layout = itemView.findViewById(R.id.layoutMessageContainer);
            innerBubble = itemView.findViewById(R.id.innerBubble);
            tvSenderName = itemView.findViewById(R.id.tvSenderName);
            tvStatus = itemView.findViewById(R.id.tvStatus);
        }
    }
}
