import React, { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { getJoinLinkPreview, joinGroupByToken } from "../../services/api";
import { getAvatarTint } from "../../theme/avatarTints";
import type { JoinLinkPreview } from "../../types/groups";
import { toUserErrorMessage } from "../../utils/apiError";
import { formatAbsoluteTimeVi } from "../../utils/dateUtils";
import { isUnlimitedMaxMembers } from "../../utils/groupMemberLimit";
import InitialsAvatar from "../InitialsAvatar";
import { Alert } from "../ui/Alert";
import { Button } from "../ui/Button";
import { ButtonLink } from "../ui/ButtonLink";
import { Card } from "../ui/Card";
import { Spinner } from "../ui/Spinner";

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
      <div className="invite-preview-card-wrapper">
        <Card>
          <Alert tone="error">{loadError}</Alert>
          <Button onClick={handleRetry} size="large" fullWidth>
            Try again
          </Button>
        </Card>
      </div>
    );
  }

  if (preview === undefined) {
    return (
      <div className="invite-preview-card-wrapper">
        <Card>
          <div className="mx-auto text-primary">
            <Spinner label="Loading the invite" />
          </div>
        </Card>
      </div>
    );
  }

  if (preview === null || preview.status === "EXPIRED" || preview.status === "REVOKED") {
    return (
      <div className="invite-preview-card-wrapper">
        <Card>
          <h1 className="text-2xl/normal font-bold wrap-anywhere">{getDeadLinkTitle(preview)}</h1>
          <p className="text-[15px]/[1.55] text-text-secondary">Ask the person who shared it for a new link.</p>
          <ButtonLink to={homePath} variant="outlined" size="large" fullWidth>
            {homeLabel}
          </ButtonLink>
        </Card>
      </div>
    );
  }

  const groupName = preview.groupName || "this group";
  const memberCount = preview.memberCount ?? 0;
  const isFull = preview.status === "FULL";

  return (
    <div className="invite-preview-card-wrapper">
      <Card>
        <p className="text-[13px] font-semibold tracking-[0.06em] text-text-muted uppercase">You're invited to join</p>
        {/* "!" because InitialsAvatar.css is outside Tailwind's layers. */}
        <div className="flex items-center gap-4 [&>.initials-avatar-wrapper]:text-[22px]!">
          <InitialsAvatar name={groupName} tint={getAvatarTint(groupName)} size={56} />
          <div>
            <h1 className="text-2xl/normal font-bold wrap-anywhere">{groupName}</h1>
            <p className="text-sm/normal text-text-muted">
              {memberCount} {memberCount === 1 ? "member" : "members"}
              {isUnlimitedMaxMembers(preview.maxMembers) ? "" : ` · up to ${preview.maxMembers}`}
            </p>
          </div>
        </div>
        {preview.description ? (
          <p className="text-[15px]/[1.55] text-text-secondary wrap-anywhere">{preview.description}</p>
        ) : null}
        {preview.createdByFullname ? (
          <div className="flex items-center gap-2.5 text-[13px] text-text-muted">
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
          <Alert tone="warning">
            This group has reached its member limit. Ask a group admin to raise it or make room.
          </Alert>
        ) : null}
        {joinError ? <Alert tone="error">{joinError}</Alert> : null}

        <div className="flex flex-col gap-2.5">
          {isFull ? null : (
            <Button onClick={handleJoin} disabled={isJoining} size="large" fullWidth>
              {getJoinLabel(isAuthenticated, isJoining, groupName)}
            </Button>
          )}
          <ButtonLink to={homePath} variant="outlined" size="large" fullWidth>
            {isFull ? homeLabel : "Not now"}
          </ButtonLink>
          {/* A full group still opens for its members, and the preview doesn't know who is one. */}
          {isFull ? (
            <Button onClick={handleJoin} disabled={isJoining} variant="text" fullWidth>
              {isAuthenticated ? "Already a member? Open the group" : "Already a member? Sign in"}
            </Button>
          ) : null}
        </div>

        <p className="text-center text-[13px] text-text-muted">
          {preview.expiresAt ? `Link expires ${formatAbsoluteTimeVi(preview.expiresAt)}` : "This link doesn't expire"}
        </p>
      </Card>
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
