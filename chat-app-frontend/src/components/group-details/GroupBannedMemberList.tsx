import React, { useEffect, useRef, useState } from "react";
import {
  Alert,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
} from "@mui/material";
import { getGroupBans, unbanGroupMember } from "../../services/api";
import { getAvatarTint } from "../../theme/avatarTints";
import type { GroupBan } from "../../types/groups";
import { formatAbsoluteTimeVi } from "../../utils/dateUtils";
import InitialsAvatar from "../InitialsAvatar";

interface GroupBannedMemberListProps {
  groupId: number | string | null | undefined;
  open: boolean;
  canUnban: boolean;
  reloadToken?: number;
}

function GroupBannedMemberList({
  groupId,
  open,
  canUnban,
  reloadToken = 0,
}: GroupBannedMemberListProps) {
  const [bans, setBans] = useState<GroupBan[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState("");
  const [pendingUnban, setPendingUnban] = useState<GroupBan | null>(null);
  const [isUnbanning, setIsUnbanning] = useState(false);
  const requestIdRef = useRef(0);

  useEffect(() => {
    if (!open || !canUnban || groupId === null || groupId === undefined) {
      return;
    }

    let isCancelled = false;
    const requestId = ++requestIdRef.current;
    setIsLoading(true);
    setError("");

    getGroupBans(groupId)
      .then((nextBans) => {
        if (isCancelled || requestId !== requestIdRef.current) {
          return;
        }
        setBans(nextBans || []);
      })
      .catch((nextError: unknown) => {
        if (isCancelled || requestId !== requestIdRef.current) {
          return;
        }
        console.error("Error loading banned users:", nextError);
        setError(toErrorMessage(nextError, "Failed to load banned users"));
      })
      .finally(() => {
        if (!isCancelled && requestId === requestIdRef.current) {
          setIsLoading(false);
        }
      });

    return () => {
      isCancelled = true;
    };
  }, [canUnban, groupId, open, reloadToken]);

  useEffect(() => {
    if (!open) {
      setPendingUnban(null);
      setError("");
    }
  }, [open]);

  if (!canUnban || groupId === null || groupId === undefined) {
    return null;
  }

  const handleConfirmUnban = async () => {
    if (!pendingUnban) {
      return;
    }

    setIsUnbanning(true);
    setError("");
    try {
      await unbanGroupMember(groupId, pendingUnban.userId);
      setBans((previous) => previous.filter((ban) => ban.userId !== pendingUnban.userId));
      setPendingUnban(null);
    } catch (unbanError: unknown) {
      console.error("Error unbanning group member:", unbanError);
      setError(toErrorMessage(unbanError, "Failed to unban group member"));
    } finally {
      setIsUnbanning(false);
    }
  };

  const pendingDisplayName = pendingUnban?.fullname?.trim() || pendingUnban?.username || "user";

  return (
    <div className="group-banned-member-list-wrapper">
      {error ? (
        <Alert severity="error" sx={{ mb: 1.5 }}>
          {error}
        </Alert>
      ) : null}

      {isLoading ? (
        <div className="group-details-spinner">
          <CircularProgress size={24} />
        </div>
      ) : (
        bans.map((ban) => {
          const displayName = ban.fullname?.trim() || ban.username;
          return (
            <div key={ban.userId} className="group-details-row">
              <InitialsAvatar name={displayName} tint={getAvatarTint(ban.username)} shape="round" size={36} />
              <div className="group-details-row-text">
                <span className="group-details-row-name">{displayName}</span>
                <span className="group-details-muted">@{ban.username}</span>
                <span className="group-details-muted">
                  Banned {formatAbsoluteTimeVi(ban.bannedAt)}
                  {ban.bannedByUsername ? ` by @${ban.bannedByUsername}` : ""}
                </span>
                {ban.reason ? <span className="group-details-muted">Reason: {ban.reason}</span> : null}
              </div>
              <Button
                size="small"
                variant="outlined"
                title={`Unban ${displayName}`}
                aria-label={`Unban ${displayName}`}
                onClick={() => setPendingUnban(ban)}
                disabled={isUnbanning}
              >
                Unban
              </Button>
            </div>
          );
        })
      )}
      {!isLoading && !bans.length ? (
        <p className="group-details-muted group-details-empty">Nobody is banned from this group.</p>
      ) : null}

      <Dialog open={Boolean(pendingUnban)} onClose={isUnbanning ? undefined : () => setPendingUnban(null)}>
        <DialogTitle>Unban user?</DialogTitle>
        <DialogContent>
          <DialogContentText>
            Unban {pendingDisplayName}
            {pendingUnban ? ` (@${pendingUnban.username})` : ""}? They will be able to rejoin if invited or
            given a valid join link.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setPendingUnban(null)} disabled={isUnbanning}>
            Cancel
          </Button>
          <Button onClick={handleConfirmUnban} variant="contained" disabled={isUnbanning}>
            {isUnbanning ? "Unbanning..." : "Unban"}
          </Button>
        </DialogActions>
      </Dialog>
    </div>
  );
}

function toErrorMessage(error: unknown, fallbackMessage: string): string {
  return error instanceof Error ? error.message : fallbackMessage;
}

export default GroupBannedMemberList;
