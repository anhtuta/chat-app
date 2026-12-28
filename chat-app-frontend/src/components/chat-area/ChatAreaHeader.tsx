import React from "react";
import { InfoIcon } from "lucide-react";
import { useGroupMemberCount } from "../../hooks/useGroupMemberCount";
import { getAvatarTint, PUBLIC_CHAT_TINT } from "../../theme/avatarTints";
import InitialsAvatar from "../InitialsAvatar";
import { IconButton } from "../ui/IconButton";
import ReconnectBanner from "./ReconnectBanner";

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
    <div className="chat-area-header-wrapper shrink-0">
      <header className="flex h-17 items-center gap-3 border-b border-border bg-surface-raised px-5">
        <InitialsAvatar name={chatName} tint={isPublic ? PUBLIC_CHAT_TINT : getAvatarTint(chatId)} />
        <div className="min-w-0 flex-1">
          <h1 className="truncate text-base/normal font-bold" title={chatName}>
            {chatName}
          </h1>
          <p className="mt-0.5 flex items-center gap-1.5 text-[13px]/normal text-text-muted">
            {audience ? <span>{audience}</span> : null}
            {audience ? <span aria-hidden="true">·</span> : null}
            <span className={`size-2 rounded-full ${isConnected ? "bg-status-success-text" : "bg-status-warning"}`} />
            <span>{isConnected ? "Connected" : "Reconnecting"}</span>
          </p>
        </div>
        {isPublic ? null : (
          <IconButton label="Group details" onClick={onOpenGroupDetails}>
            <InfoIcon size={20} />
          </IconButton>
        )}
      </header>
      {isConnected ? null : <ReconnectBanner />}
    </div>
  );
}

export default ChatAreaHeader;
