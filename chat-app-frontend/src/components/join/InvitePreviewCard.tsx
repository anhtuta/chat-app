import React, { useEffect, useState } from "react";
import { Link as RouterLink, useNavigate } from "react-router-dom";
import { Alert, Button, CircularProgress } from "@mui/material";
import { getJoinLinkPreview, joinGroupByToken } from "../../services/api";
import { getAvatarTint } from "../../theme/avatarTints";
import type { JoinLinkPreview } from "../../types/groups";
import { toUserErrorMessage } from "../../utils/apiError";
import { formatAbsoluteTimeVi } from "../../utils/dateUtils";
import { isUnlimitedMaxMembers } from "../../utils/groupMemberLimit";
import InitialsAvatar from "../InitialsAvatar";

interface InvitePreviewCardProps {
  token: string;
  isAuthenticated: boolean;
}

/** The invite behind a join link. Give it the token as `key`, so a new token starts over. */
function InvitePreviewCard({ token, isAuthenticated }: InvitePreviewCardProps) {
  const navigate = useNavigate();
  /** Undefined while loading, null when the token is unknown. */
  const [preview, setPreview] = useState<JoinLinkPreview | null | undefined>(undefined);
  const [loadError, setLoadError] = useState("");
  const [loadAttempt, setLoadAttempt] = useState(0);
  const [joinError, setJoinError] = useState("");
  const [isJoining, setIsJoining] = useState(false);

  useEffect(() => {
    let canceled = false;
    getJoinLinkPreview(token)
      .then((nextPreview) => {
        if (!canceled) {
          setPreview(nextPreview);
        }
      })
      .catch((error: unknown) => {
        console.error("Error loading the invite:", error);
        if (!canceled) {
          setLoadError(toUserErrorMessage(error, "Failed to load the invite"));
        }
      });
    return () => {
      canceled = true;
    };
  }, [token, loadAttempt]);

  const handleRetry = () => {
    setLoadError("");
    setLoadAttempt((previous) => previous + 1);
  };

  const handleJoin = async () => {
    if (!isAuthenticated) {
      navigate(`/login?redirect=${encodeURIComponent(`/join/${encodeURIComponent(token)}`)}`);
      return;
    }

    setIsJoining(true);
    setJoinError("");
    try {
      const membership = await joinGroupByToken(token);
      if (!membership.groupId) {
        throw new Error("Joined successfully, but group id was missing from the response");
      }
      navigate(`/group/${membership.groupId}`, {
        replace: true,
        state: {
          joinedViaLink: true,
          groupName: membership.groupName || undefined,
        },
      });
    } catch (error: unknown) {
      console.error("Error joining group via token:", error);
      setJoinError(toUserErrorMessage(error, "Failed to join group"));
      setIsJoining(false);
    }
  };

  const homePath = isAuthenticated ? "/group/public" : "/login";
  const homeLabel = isAuthenticated ? "Back to chats" : "Go to sign in";

  if (loadError) {
    return (
      <div className="invite-preview-card-wrapper join-card">
        <Alert severity="error">{loadError}</Alert>
        <Button onClick={handleRetry} variant="contained" size="large" fullWidth>
          Try again
        </Button>
      </div>
    );
  }

  if (preview === undefined) {
    return (
      <div className="invite-preview-card-wrapper join-card">
        <CircularProgress aria-label="Loading the invite" sx={{ mx: "auto" }} />
      </div>
    );
  }

  if (preview === null || preview.status === "EXPIRED" || preview.status === "REVOKED") {
    return (
      <div className="invite-preview-card-wrapper join-card">
        <h1>{getDeadLinkTitle(preview)}</h1>
        <p className="invite-preview-description">Ask the person who shared it for a new link.</p>
        <Button component={RouterLink} to={homePath} variant="outlined" size="large" fullWidth>
          {homeLabel}
        </Button>
      </div>
    );
  }

  const groupName = preview.groupName || "this group";
  const memberCount = preview.memberCount ?? 0;
  const isFull = preview.status === "FULL";

  return (
    <div className="invite-preview-card-wrapper join-card">
      <p className="invite-preview-eyebrow">You're invited to join</p>
      <div className="invite-preview-group">
        <InitialsAvatar name={groupName} tint={getAvatarTint(groupName)} size={56} />
        <div>
          <h1>{groupName}</h1>
          <p>
            {memberCount} {memberCount === 1 ? "member" : "members"}
            {isUnlimitedMaxMembers(preview.maxMembers) ? "" : ` · up to ${preview.maxMembers}`}
          </p>
        </div>
      </div>
      {preview.description ? <p className="invite-preview-description">{preview.description}</p> : null}
      {preview.createdByFullname ? (
        <div className="invite-preview-inviter">
          <InitialsAvatar
            name={preview.createdByFullname}
            tint={getAvatarTint(preview.createdByFullname)}
            shape="round"
            size={32}
          />
          <span>{preview.createdByFullname} invited you</span>
        </div>
      ) : null}

      {isFull ? (
        <p className="invite-preview-full" role="alert">
          This group has reached its member limit. Ask a group admin to raise it or make room.
        </p>
      ) : null}
      {joinError ? <Alert severity="error">{joinError}</Alert> : null}

      <div className="invite-preview-actions">
        {isFull ? null : (
          <Button onClick={handleJoin} disabled={isJoining} variant="contained" size="large" fullWidth>
            {getJoinLabel(isAuthenticated, isJoining, groupName)}
          </Button>
        )}
        <Button component={RouterLink} to={homePath} variant="outlined" size="large" fullWidth>
          {isFull ? homeLabel : "Not now"}
        </Button>
        {/* A full group still opens for its members, and the preview doesn't know who is one. */}
        {isFull ? (
          <Button onClick={handleJoin} disabled={isJoining} fullWidth>
            {isAuthenticated ? "Already a member? Open the group" : "Already a member? Sign in"}
          </Button>
        ) : null}
      </div>

      <p className="invite-preview-expiry">
        {preview.expiresAt ? `Link expires ${formatAbsoluteTimeVi(preview.expiresAt)}` : "This link doesn't expire"}
      </p>
    </div>
  );
}

function getDeadLinkTitle(preview: JoinLinkPreview | null): string {
  if (preview === null) {
    return "This invite link doesn't work";
  }
  return preview.status === "EXPIRED" ? "This invite link has expired" : "This invite link was revoked";
}

function getJoinLabel(isAuthenticated: boolean, isJoining: boolean, groupName: string): string {
  if (!isAuthenticated) {
    return "Sign in to join";
  }
  return isJoining ? "Joining..." : `Join ${groupName}`;
}

export default InvitePreviewCard;
