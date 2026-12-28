import React, { useEffect, useRef, useState } from "react";
import { getGroupBans, unbanGroupMember } from "../../services/api";
import type { GroupBan } from "../../types/groups";
import { formatAbsoluteTimeVi } from "../../utils/dateUtils";
import { Alert } from "../ui/Alert";
import { Button } from "../ui/Button";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { Spinner } from "../ui/Spinner";
import EmptyNote from "./EmptyNote";
import PersonRow from "./PersonRow";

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
        <div className="mb-3">
          <Alert tone="error">{error}</Alert>
        </div>
      ) : null}

      {isLoading ? (
        <Spinner isCentered />
      ) : (
        bans.map((ban) => {
          const displayName = ban.fullname?.trim() || ban.username;
          const details = [
            `Banned ${formatAbsoluteTimeVi(ban.bannedAt)}${ban.bannedByUsername ? ` by @${ban.bannedByUsername}` : ""}`,
          ];
          if (ban.reason) {
            details.push(`Reason: ${ban.reason}`);
          }
          return (
            <PersonRow key={ban.userId} username={ban.username} displayName={displayName} details={details}>
              <Button
                variant="outlined"
                title={`Unban ${displayName}`}
                aria-label={`Unban ${displayName}`}
                onClick={() => setPendingUnban(ban)}
                disabled={isUnbanning}
              >
                Unban
              </Button>
            </PersonRow>
          );
        })
      )}
      {!isLoading && !bans.length ? <EmptyNote>Nobody is banned from this group.</EmptyNote> : null}

      <ConfirmDialog
        open={Boolean(pendingUnban)}
        title="Unban user?"
        confirmLabel={isUnbanning ? "Unbanning..." : "Unban"}
        onConfirm={handleConfirmUnban}
        onClose={() => setPendingUnban(null)}
        isBusy={isUnbanning}
      >
        <p>
          Unban {pendingDisplayName}
          {pendingUnban ? ` (@${pendingUnban.username})` : ""}? They will be able to rejoin if invited or given a valid
          join link.
        </p>
      </ConfirmDialog>
    </div>
  );
}

function toErrorMessage(error: unknown, fallbackMessage: string): string {
  return error instanceof Error ? error.message : fallbackMessage;
}

export default GroupBannedMemberList;
