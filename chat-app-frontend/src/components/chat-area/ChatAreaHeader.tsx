import React from "react";
import { IconButton } from "@mui/material";
import InfoOutlinedIcon from "@mui/icons-material/InfoOutlined";
import { useGroupMemberCount } from "../../hooks/useGroupMemberCount";
import { getAvatarTint, PUBLIC_CHAT_TINT } from "../../theme/avatarTints";
import InitialsAvatar from "../InitialsAvatar";
import ReconnectBanner from "./ReconnectBanner";
import "./ChatAreaHeader.css";

interface ChatAreaHeaderProps {
  chatId: "public" | number;
  chatName: string;
  isConnected: boolean;
  isLoading: boolean;
  /** Id of the newest message that changed the membership, so the member count is read again. */
  membershipRevision: number | null;
  onOpenGroupDetails?: () => void;
}

function ChatAreaHeader({
  chatId,
  chatName,
  isConnected,
  isLoading,
  membershipRevision,
  onOpenGroupDetails,
}: ChatAreaHeaderProps) {
  const isPublic = chatId === "public";
  const memberCount = useGroupMemberCount({
    groupId: isPublic ? null : chatId,
    enabled: !isLoading,
    revision: membershipRevision,
  });

  let audience = "";
  if (isPublic) {
    audience = "Everyone";
  } else if (memberCount !== null) {
    audience = `${memberCount} ${memberCount === 1 ? "member" : "members"}`;
  }

  return (
    <div className="chat-area-header-wrapper">
      <header className="chat-area-header">
        <InitialsAvatar name={chatName} tint={isPublic ? PUBLIC_CHAT_TINT : getAvatarTint(chatId)} />
        <div className="chat-area-header-text">
          <h1 title={chatName}>{chatName}</h1>
          <p>
            {audience ? <span>{audience}</span> : null}
            {audience ? <span aria-hidden="true">·</span> : null}
            <span className={`chat-area-header-dot ${isConnected ? "connected" : "reconnecting"}`} />
            <span>{isConnected ? "Connected" : "Reconnecting"}</span>
          </p>
        </div>
        {isPublic ? null : (
          <IconButton onClick={onOpenGroupDetails} title="Group details" aria-label="Group details">
            <InfoOutlinedIcon fontSize="small" />
          </IconButton>
        )}
      </header>
      {isConnected ? null : <ReconnectBanner />}
    </div>
  );
}

export default ChatAreaHeader;
