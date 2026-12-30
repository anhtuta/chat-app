import React, { useEffect, useMemo, useRef, useState } from "react";
import { Trash2Icon } from "lucide-react";
import {
  createGroupJoinLink,
  getGroupJoinLinks,
  revokeGroupJoinLink,
} from "../../services/api";
import type { GroupJoinLink } from "../../types/groups";
import { formatAbsoluteTimeVi } from "../../utils/dateUtils";
import { buildJoinLinkUrl } from "../../utils/joinLinks";
import { Alert } from "../ui/Alert";
import { Button } from "../ui/Button";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { HelpText } from "../ui/HelpText";
import { IconButton } from "../ui/IconButton";
import { Select } from "../ui/Select";
import { Spinner } from "../ui/Spinner";
import EmptyNote from "./EmptyNote";

type ExpiryOption = "none" | "1d" | "7d" | "30d";
type JoinLinkStatus = "ACTIVE" | "EXPIRED" | "REVOKED";

const EXPIRY_OPTIONS: { value: ExpiryOption; label: string }[] = [
  { value: "none", label: "Never" },
  { value: "1d", label: "In 1 day" },
  { value: "7d", label: "In 7 days" },
  { value: "30d", label: "In 30 days" },
];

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
      <div className="mb-4 flex items-end gap-2">
        <div className="flex-1">
          <Select
            label="New link expires"
            value={expiryOption}
            onChange={setExpiryOption}
            options={EXPIRY_OPTIONS}
            disabled={isCreating}
          />
        </div>
        {/* As high as the select. */}
        <div className="flex h-11">
          <Button
            onClick={() => {
              void handleCreate();
            }}
            disabled={isCreating || isLoading}
          >
            {isCreating ? "Creating..." : "Create link"}
          </Button>
        </div>
      </div>

      {error ? (
        <div className="mb-3">
          <Alert tone="error">{error}</Alert>
        </div>
      ) : null}

      {isLoading ? (
        <Spinner isCentered />
      ) : (
        displayLinks.map((link) => {
          const status = resolveJoinLinkStatus(link);
          const isActive = status === "ACTIVE";
          const token = link.token;
          const url = token ? buildJoinLinkUrl(token) : "";
          const isOwn = Boolean(currentUsername) && link.createdByUsername === currentUsername;
          return (
            <div key={link.id} className="mb-2.5 rounded-xl border border-border p-3">
              <div className="flex min-h-8.5 items-center gap-2 text-[13px]">
                <span
                  className={`flex-1 truncate ${token ? "font-mono" : ""} ${isActive ? "" : "text-text-muted line-through"}`}
                  title={url || undefined}
                >
                  {url || `Link #${link.id}`}
                </span>
                {isActive ? null : (
                  <span className="text-xs font-semibold text-text-muted">
                    {status === "REVOKED" ? "Revoked" : "Expired"}
                  </span>
                )}
                {isActive && token ? (
                  <Button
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
                    tone="danger"
                    label={`Revoke join link #${link.id}`}
                    title="Revoke join link"
                    onClick={() => setPendingRevoke(link)}
                    disabled={isRevoking}
                  >
                    <Trash2Icon size={20} />
                  </IconButton>
                ) : null}
              </div>
              <HelpText>
                Created by {isOwn ? "you" : `@${link.createdByUsername ?? "unknown"}`}
                {" · "}
                {formatAbsoluteTimeVi(link.createdAt)}
                {" · "}
                {link.expiresAt ? `Expires ${formatAbsoluteTimeVi(link.expiresAt)}` : "Never expires"}
              </HelpText>
              {isActive ? (
                <HelpText>
                  {token
                    ? "Copy it now. It can't be shown again after you close this panel."
                    : "The address was only shown when the link was created."}
                </HelpText>
              ) : null}
            </div>
          );
        })
      )}
      {!isLoading && !displayLinks.length ? (
        <EmptyNote title="No invite links yet">Pick an expiry and create one to invite people.</EmptyNote>
      ) : null}

      <ConfirmDialog
        open={Boolean(pendingRevoke)}
        title="Revoke join link?"
        confirmLabel={isRevoking ? "Revoking..." : "Revoke"}
        onConfirm={handleConfirmRevoke}
        onClose={() => setPendingRevoke(null)}
        isBusy={isRevoking}
        isDangerous
      >
        <p>Revoke link #{pendingRevoke?.id}? People with this token will no longer be able to join.</p>
      </ConfirmDialog>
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
