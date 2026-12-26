import React, { useEffect, useId, useMemo, useRef, useState } from "react";
import {
  Alert,
  Button,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  IconButton,
  MenuItem,
  Select,
} from "@mui/material";
import DeleteOutlineIcon from "@mui/icons-material/DeleteOutlined";
import {
  createGroupJoinLink,
  getGroupJoinLinks,
  revokeGroupJoinLink,
} from "../../services/api";
import type { GroupJoinLink } from "../../types/groups";
import { formatAbsoluteTimeVi } from "../../utils/dateUtils";
import { buildJoinLinkUrl } from "../../utils/joinLinks";

type ExpiryOption = "none" | "1d" | "7d" | "30d";
type JoinLinkStatus = "ACTIVE" | "EXPIRED" | "REVOKED";

interface GroupJoinLinksSectionProps {
  groupId: number | string | null | undefined;
  open: boolean;
  canManageJoinLinks: boolean;
  currentUsername?: string | null;
}

function GroupJoinLinksSection({
  groupId,
  open,
  canManageJoinLinks,
  currentUsername,
}: GroupJoinLinksSectionProps) {
  const [links, setLinks] = useState<GroupJoinLink[]>([]);
  const [knownTokensById, setKnownTokensById] = useState<Record<number, string>>({});
  const [expiryOption, setExpiryOption] = useState<ExpiryOption>("7d");
  const [isLoading, setIsLoading] = useState(false);
  const [isCreating, setIsCreating] = useState(false);
  const [isRevoking, setIsRevoking] = useState(false);
  const [error, setError] = useState("");
  const [copiedLinkId, setCopiedLinkId] = useState<number | null>(null);
  const [pendingRevoke, setPendingRevoke] = useState<GroupJoinLink | null>(null);
  const id = useId();
  const requestIdRef = useRef(0);

  useEffect(() => {
    if (!open || !canManageJoinLinks || groupId === null || groupId === undefined) {
      return;
    }

    let isCancelled = false;
    const requestId = ++requestIdRef.current;
    setIsLoading(true);
    setError("");

    getGroupJoinLinks(groupId)
      .then((nextLinks) => {
        if (isCancelled || requestId !== requestIdRef.current) {
          return;
        }
        setLinks(nextLinks || []);
      })
      .catch((nextError: unknown) => {
        if (isCancelled || requestId !== requestIdRef.current) {
          return;
        }
        console.error("Error loading join links:", nextError);
        setError(toErrorMessage(nextError, "Failed to load join links"));
      })
      .finally(() => {
        if (!isCancelled && requestId === requestIdRef.current) {
          setIsLoading(false);
        }
      });

    return () => {
      isCancelled = true;
    };
  }, [canManageJoinLinks, groupId, open]);

  useEffect(() => {
    if (!open) {
      setExpiryOption("7d");
      setError("");
      setCopiedLinkId(null);
      setPendingRevoke(null);
      setKnownTokensById({});
    }
  }, [open]);

  const displayLinks = useMemo(
    () =>
      links.map((link) => ({
        ...link,
        token: link.token || knownTokensById[link.id] || null,
      })),
    [knownTokensById, links],
  );

  if (!canManageJoinLinks || groupId === null || groupId === undefined) {
    return null;
  }

  const handleCreate = async () => {
    setIsCreating(true);
    setError("");
    try {
      const created = await createGroupJoinLink(groupId, toExpiresAtIso(expiryOption));
      setLinks((previous) => [created, ...previous.filter((link) => link.id !== created.id)]);
      if (created.token) {
        setKnownTokensById((previous) => ({ ...previous, [created.id]: created.token as string }));
      }
    } catch (createError: unknown) {
      console.error("Error creating join link:", createError);
      setError(toErrorMessage(createError, "Failed to create join link"));
    } finally {
      setIsCreating(false);
    }
  };

  const handleCopy = async (linkId: number, token: string) => {
    try {
      await navigator.clipboard.writeText(buildJoinLinkUrl(token));
      setCopiedLinkId(linkId);
    } catch (copyError: unknown) {
      console.error("Error copying join link:", copyError);
      setError("Failed to copy join link");
    }
  };

  const handleConfirmRevoke = async () => {
    if (!pendingRevoke) {
      return;
    }

    setIsRevoking(true);
    setError("");
    try {
      await revokeGroupJoinLink(groupId, pendingRevoke.id);
      const revokedAt = new Date().toISOString();
      setLinks((previous) =>
        previous.map((link) =>
          link.id === pendingRevoke.id ? { ...link, revokedAt } : link,
        ),
      );
      setPendingRevoke(null);
    } catch (revokeError: unknown) {
      console.error("Error revoking join link:", revokeError);
      setError(toErrorMessage(revokeError, "Failed to revoke join link"));
    } finally {
      setIsRevoking(false);
    }
  };

  return (
    <div className="group-join-links-section-wrapper">
      <div className="group-join-links-section-create">
        <div>
          <label id={`${id}-expiry-label`} htmlFor={`${id}-expiry`}>New link expires</label>
          <Select
            id={`${id}-expiry`}
            labelId={`${id}-expiry-label`}
            value={expiryOption}
            onChange={(event) => setExpiryOption(event.target.value as ExpiryOption)}
            disabled={isCreating}
            fullWidth
            size="small"
          >
            <MenuItem value="none">Never</MenuItem>
            <MenuItem value="1d">In 1 day</MenuItem>
            <MenuItem value="7d">In 7 days</MenuItem>
            <MenuItem value="30d">In 30 days</MenuItem>
          </Select>
        </div>
        <Button
          variant="contained"
          onClick={() => {
            void handleCreate();
          }}
          disabled={isCreating || isLoading}
        >
          {isCreating ? "Creating..." : "Create link"}
        </Button>
      </div>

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
        displayLinks.map((link) => {
          const status = resolveJoinLinkStatus(link);
          const isActive = status === "ACTIVE";
          const token = link.token;
          const url = token ? buildJoinLinkUrl(token) : "";
          const isOwn = Boolean(currentUsername) && link.createdByUsername === currentUsername;
          return (
            <div key={link.id} className={`group-join-link ${isActive ? "" : "inactive"}`}>
              <div className="group-join-link-main">
                {token ? <code title={url}>{url}</code> : <span>Link #{link.id}</span>}
                {isActive ? null : (
                  <span className="group-join-link-status">{status === "REVOKED" ? "Revoked" : "Expired"}</span>
                )}
                {isActive && token ? (
                  <Button
                    size="small"
                    variant="outlined"
                    title="Copy join link"
                    onClick={() => {
                      void handleCopy(link.id, token);
                    }}
                  >
                    {copiedLinkId === link.id ? "Copied" : "Copy"}
                  </Button>
                ) : null}
                {isActive ? (
                  <IconButton
                    size="small"
                    color="error"
                    title="Revoke join link"
                    aria-label={`Revoke join link #${link.id}`}
                    onClick={() => setPendingRevoke(link)}
                    disabled={isRevoking}
                  >
                    <DeleteOutlineIcon fontSize="small" />
                  </IconButton>
                ) : null}
              </div>
              <p className="group-details-muted">
                Created by {isOwn ? "you" : `@${link.createdByUsername ?? "unknown"}`}
                {" · "}
                {formatAbsoluteTimeVi(link.createdAt)}
                {" · "}
                {link.expiresAt ? `Expires ${formatAbsoluteTimeVi(link.expiresAt)}` : "Never expires"}
              </p>
              {isActive ? (
                <p className="group-details-muted">
                  {token
                    ? "Copy it now. It can't be shown again after you close this panel."
                    : "The address was only shown when the link was created."}
                </p>
              ) : null}
            </div>
          );
        })
      )}
      {!isLoading && !displayLinks.length ? (
        <p className="group-details-muted group-details-empty">
          <strong>No invite links yet</strong>
          Pick an expiry and create one to invite people.
        </p>
      ) : null}

      <Dialog open={Boolean(pendingRevoke)} onClose={isRevoking ? undefined : () => setPendingRevoke(null)}>
        <DialogTitle>Revoke join link?</DialogTitle>
        <DialogContent>
          <DialogContentText>
            Revoke link #{pendingRevoke?.id}? People with this token will no longer be able to join.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setPendingRevoke(null)} disabled={isRevoking}>
            Cancel
          </Button>
          <Button
            onClick={handleConfirmRevoke}
            color="error"
            variant="contained"
            disabled={isRevoking}
          >
            {isRevoking ? "Revoking..." : "Revoke"}
          </Button>
        </DialogActions>
      </Dialog>
    </div>
  );
}

function toExpiresAtIso(option: ExpiryOption): string | null {
  if (option === "none") {
    return null;
  }
  const days = option === "1d" ? 1 : option === "7d" ? 7 : 30;
  // Absolute UTC instant so browser TZ and server Instant.now() agree on ACTIVE/EXPIRED.
  return new Date(Date.now() + days * 24 * 60 * 60 * 1000).toISOString();
}

function resolveJoinLinkStatus(link: GroupJoinLink): JoinLinkStatus {
  if (link.revokedAt) {
    return "REVOKED";
  }
  if (link.expiresAt && new Date(link.expiresAt).getTime() <= Date.now()) {
    return "EXPIRED";
  }
  return "ACTIVE";
}

function toErrorMessage(error: unknown, fallbackMessage: string): string {
  return error instanceof Error ? error.message : fallbackMessage;
}

export default GroupJoinLinksSection;
