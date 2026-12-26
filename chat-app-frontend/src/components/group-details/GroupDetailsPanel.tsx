import React, { useEffect, useId, useMemo, useRef, useState } from "react";
import { Alert, CircularProgress, Drawer, IconButton, Tab, Tabs } from "@mui/material";
import CloseIcon from "@mui/icons-material/Close";
import { useGroupMemberCount } from "../../hooks/useGroupMemberCount";
import { getGroupDetails, updateGroupDetails } from "../../services/api";
import { getAvatarTint } from "../../theme/avatarTints";
import type { ChatGroup } from "../../types/groups";
import {
  formatMaxMembersInput,
  isUnlimitedMaxMembers,
  maxMembersEquals,
  parseMaxMembersInput,
} from "../../utils/groupMemberLimit";
import InitialsAvatar from "../InitialsAvatar";
import GroupBannedMemberList from "./GroupBannedMemberList";
import GroupJoinLinksSection from "./GroupJoinLinksSection";
import GroupMemberList from "./GroupMemberList";
import GroupProfileSection from "./GroupProfileSection";
import LeaveGroupSection from "./LeaveGroupSection";
import RoleSummary from "./RoleSummary";
import "./GroupDetailsPanel.css";

type PanelTab = "overview" | "members" | "links" | "banned";

interface GroupDetailsPanelProps {
  open: boolean;
  groupId: number | string | null | undefined;
  initialGroup: ChatGroup | null;
  currentUsername?: string | null;
  roleChangeSignal?: number;
  profileChangeSignal?: number;
  onClose: () => void;
  onGroupUpdated?: (group: ChatGroup) => void;
  onGroupLeft?: (groupId: number | string) => void;
}

function GroupDetailsPanel({
  open,
  groupId,
  initialGroup,
  currentUsername,
  roleChangeSignal = 0,
  profileChangeSignal = 0,
  onClose,
  onGroupUpdated,
  onGroupLeft,
}: GroupDetailsPanelProps) {
  const [groupDetails, setGroupDetails] = useState<ChatGroup | null>(initialGroup);
  const [groupName, setGroupName] = useState(initialGroup?.name || "");
  const [description, setDescription] = useState(initialGroup?.description || "");
  const [maxMembersInput, setMaxMembersInput] = useState(formatMaxMembersInput(initialGroup?.maxMembers));
  const [isLoading, setIsLoading] = useState(false);
  const [isSaving, setIsSaving] = useState(false);
  const [isSaved, setIsSaved] = useState(false);
  const [error, setError] = useState("");
  const [bannedReloadToken, setBannedReloadToken] = useState(0);
  const [membersRevision, setMembersRevision] = useState(0);
  const [selectedTab, setSelectedTab] = useState<PanelTab>("overview");
  const id = useId();
  const initialGroupRef = useRef(initialGroup);
  initialGroupRef.current = initialGroup;

  // Seed form when the panel opens or the selected group changes — not when the
  // parent replaces initialGroup identity (e.g. sidebar refresh), so unsaved edits survive.
  useEffect(() => {
    if (!open) {
      return;
    }
    const seed = initialGroupRef.current;
    setGroupDetails((previous) => (seed ? { ...seed, currentUserPermissions: pickPermissions(seed, previous) } : seed));
    setGroupName(seed?.name || "");
    setDescription(seed?.description || "");
    setMaxMembersInput(formatMaxMembersInput(seed?.maxMembers));
    setError("");
  }, [groupId, open, profileChangeSignal]);

  useEffect(() => {
    if (!open || groupId === null || groupId === undefined) {
      return;
    }

    let isCancelled = false;
    setIsLoading(true);
    setError("");

    getGroupDetails(groupId)
      .then((nextGroup) => {
        if (isCancelled) {
          return;
        }
        // Detail API omits authoritative unread; keep the list/sidebar value already in local state.
        setGroupDetails((previous) => ({
          ...nextGroup,
          unreadCount: previous?.unreadCount,
        }));
        setGroupName(nextGroup.name || "");
        setDescription(nextGroup.description || "");
        setMaxMembersInput(formatMaxMembersInput(nextGroup.maxMembers));
      })
      .catch((nextError: unknown) => {
        if (isCancelled) {
          return;
        }
        console.error("Error loading group details:", nextError);
        setError(toErrorMessage(nextError, "Failed to load group details"));
      })
      .finally(() => {
        if (!isCancelled) {
          setIsLoading(false);
        }
      });

    return () => {
      isCancelled = true;
    };
  }, [groupId, open]);

  useEffect(() => {
    if (!open || !initialGroup) {
      return;
    }

    setGroupDetails((previous) => {
      if (!previous || Number(previous.id) !== Number(initialGroup.id)) {
        return previous;
      }
      return {
        ...previous,
        currentUserRole: initialGroup.currentUserRole ?? previous.currentUserRole,
        currentUserPermissions: pickPermissions(initialGroup, previous),
        unreadCount: initialGroup.unreadCount ?? previous.unreadCount,
      };
    });
  }, [initialGroup, open]);

  const permissions = groupDetails?.currentUserPermissions || [];
  const canManageGroupDetails = permissions.includes("MANAGE_GROUP_DETAILS");
  const canUnbanMembers = permissions.includes("UNBAN_MEMBERS");
  const canManageJoinLinks = permissions.includes("CREATE_JOIN_LINK");
  const normalizedName = groupName.trim();
  const normalizedDescription = description.trim();
  const normalizedDescriptionOrNull = normalizedDescription ? normalizedDescription : null;

  const parsedMaxMembers = parseMaxMembersInput(maxMembersInput);

  const hasChanges = useMemo(() => {
    if (!groupDetails) {
      return false;
    }
    const maxMembersChanged = parsedMaxMembers.ok === false
      || !maxMembersEquals(parsedMaxMembers.value, groupDetails.maxMembers);
    return normalizedName !== (groupDetails.name || "")
      || normalizedDescriptionOrNull !== (groupDetails.description || null)
      || maxMembersChanged;
  }, [groupDetails, normalizedDescriptionOrNull, normalizedName, parsedMaxMembers]);

  const handleSave = async () => {
    if (!groupDetails) {
      return;
    }
    if (!normalizedName) {
      setError("Group name is required");
      return;
    }
    const parsed = parseMaxMembersInput(maxMembersInput);
    if (parsed.ok === false) {
      setError(parsed.message);
      return;
    }

    setIsSaving(true);
    setError("");
    try {
      const updatedGroup = await updateGroupDetails(groupDetails.id, {
        name: normalizedName,
        description: normalizedDescriptionOrNull,
        ...(maxMembersEquals(parsed.value, groupDetails.maxMembers)
          ? {}
          : { maxMembers: parsed.value }),
      });
      // PATCH returns group metadata only; keep role/permissions/unread from prior state.
      const mergedGroup: ChatGroup = {
        ...groupDetails,
        ...updatedGroup,
        unreadCount: groupDetails.unreadCount,
        currentUserRole: groupDetails.currentUserRole,
        currentUserPermissions: groupDetails.currentUserPermissions,
      };
      setGroupDetails(mergedGroup);
      setIsSaved(true);
      onGroupUpdated?.(mergedGroup);
    } catch (saveError: unknown) {
      console.error("Error updating group details:", saveError);
      setError(toErrorMessage(saveError, "Failed to update group details"));
    } finally {
      setIsSaving(false);
    }
  };

  const refreshAccessAfterLeadershipTransfer = async () => {
    if (groupId === null || groupId === undefined) {
      return;
    }

    try {
      const nextGroup = await getGroupDetails(groupId);
      const mergedGroup: ChatGroup = {
        ...nextGroup,
        unreadCount: groupDetails?.unreadCount,
      };
      setGroupDetails(mergedGroup);
      setMaxMembersInput(formatMaxMembersInput(mergedGroup.maxMembers));
      onGroupUpdated?.(mergedGroup);
    } catch (refreshError: unknown) {
      console.error("Error refreshing group details after leadership transfer:", refreshError);
      setError(toErrorMessage(refreshError, "Failed to refresh group access after transfer"));
    }
  };

  const numericGroupId = groupId === null || groupId === undefined ? null : Number(groupId);
  const memberCount = useGroupMemberCount({
    groupId: numericGroupId,
    enabled: open,
    revision: membersRevision,
  });
  const maxMembers = groupDetails?.maxMembers;
  const displayName = groupDetails?.name || "Group";
  const subtitle = [
    memberCount === null ? "" : `${memberCount} ${memberCount === 1 ? "member" : "members"}`,
    isUnlimitedMaxMembers(maxMembers) ? "no limit" : `up to ${maxMembers}`,
  ].filter(Boolean).join(" · ");

  const tabs: { value: PanelTab; label: string }[] = [
    { value: "overview", label: "Overview" },
    { value: "members", label: "Members" },
  ];
  if (canManageJoinLinks) {
    tabs.push({ value: "links", label: "Invite links" });
  }
  if (canUnbanMembers) {
    tabs.push({ value: "banned", label: "Banned" });
  }
  // The open tab can go away when the user's role changes.
  const activeTab = tabs.some((tab) => tab.value === selectedTab) ? selectedTab : "overview";

  // Hidden tabs stay mounted: a new invite link's token is only kept in the links tab's state.
  const tabPanelProps = (tab: PanelTab) => ({
    role: "tabpanel",
    id: `${id}-panel-${tab}`,
    "aria-labelledby": `${id}-tab-${tab}`,
    className: "group-details-tab-panel",
    hidden: activeTab !== tab,
  });

  return (
    <div className="group-details-panel-wrapper">
      <Drawer
        anchor="right"
        open={open}
        onClose={isSaving ? undefined : onClose}
        slotProps={{
          paper: {
            role: "dialog",
            "aria-modal": true,
            "aria-labelledby": `${id}-title`,
            className: "group-details-panel",
          },
          backdrop: { className: "group-details-panel-backdrop" },
        }}
      >
        <div className="group-details-panel-header">
          <InitialsAvatar name={displayName} tint={getAvatarTint(numericGroupId ?? displayName)} size={48} />
          <div className="group-details-panel-heading">
            <h2 id={`${id}-title`} title={displayName}>{displayName}</h2>
            <p className="group-details-muted">{subtitle}</p>
          </div>
          <IconButton
            onClick={onClose}
            disabled={isSaving}
            title="Close group details"
            aria-label="Close group details"
          >
            <CloseIcon fontSize="small" />
          </IconButton>
        </div>

        {isLoading ? (
          <div className="group-details-panel-loading">
            <CircularProgress size={28} />
          </div>
        ) : (
          <>
            <Tabs
              value={activeTab}
              onChange={(_event, tab: PanelTab) => setSelectedTab(tab)}
              aria-label="Group details"
              className="group-details-panel-tabs"
            >
              {tabs.map((tab) => (
                <Tab
                  key={tab.value}
                  value={tab.value}
                  label={tab.label}
                  id={`${id}-tab-${tab.value}`}
                  aria-controls={`${id}-panel-${tab.value}`}
                />
              ))}
            </Tabs>

            <div className="group-details-panel-body">
              {error ? <Alert severity="error">{error}</Alert> : null}

              <div {...tabPanelProps("overview")}>
                <div className="group-details-overview">
                  <GroupProfileSection
                    groupName={groupName}
                    description={description}
                    maxMembersInput={maxMembersInput}
                    canManageGroupDetails={canManageGroupDetails}
                    canSave={!isSaving && Boolean(normalizedName) && hasChanges}
                    isSaving={isSaving}
                    isSaved={isSaved && !hasChanges}
                    onGroupNameChange={setGroupName}
                    onDescriptionChange={setDescription}
                    onMaxMembersChange={setMaxMembersInput}
                    onSave={() => {
                      void handleSave();
                    }}
                  />
                  <RoleSummary currentUserRole={groupDetails?.currentUserRole} permissions={permissions} />
                  {groupId !== null && groupId !== undefined ? (
                    <LeaveGroupSection
                      groupId={groupId}
                      groupName={groupDetails?.name || groupName}
                      currentUserRole={groupDetails?.currentUserRole}
                      disabled={isSaving}
                      onLeft={() => onGroupLeft?.(groupId)}
                    />
                  ) : null}
                </div>
              </div>

              <div {...tabPanelProps("members")}>
                <GroupMemberList
                  open={open}
                  groupId={groupId}
                  maxMembers={groupDetails?.maxMembers}
                  currentUsername={currentUsername}
                  currentUserRole={groupDetails?.currentUserRole}
                  currentUserPermissions={permissions}
                  roleChangeSignal={roleChangeSignal}
                  onMembersChanged={() => setMembersRevision((previous) => previous + 1)}
                  onMemberBanned={() => setBannedReloadToken((previous) => previous + 1)}
                  onLeadershipTransferred={() => {
                    void refreshAccessAfterLeadershipTransfer();
                  }}
                />
              </div>

              {canManageJoinLinks ? (
                <div {...tabPanelProps("links")}>
                  <GroupJoinLinksSection
                    open={open}
                    groupId={groupId}
                    canManageJoinLinks={canManageJoinLinks}
                    currentUsername={currentUsername}
                  />
                </div>
              ) : null}

              {canUnbanMembers ? (
                <div {...tabPanelProps("banned")}>
                  <GroupBannedMemberList
                    open={open}
                    groupId={groupId}
                    canUnban={canUnbanMembers}
                    reloadToken={bannedReloadToken}
                  />
                </div>
              ) : null}
            </div>
          </>
        )}
      </Drawer>
    </div>
  );
}

function toErrorMessage(error: unknown, fallbackMessage: string): string {
  return error instanceof Error ? error.message : fallbackMessage;
}

export default GroupDetailsPanel;

/**
 * The incoming permissions, or the ones already known for the same group when the incoming list is
 * empty. Empty means "not loaded": every role has at least one permission (record b-54).
 */
function pickPermissions(incoming: ChatGroup, known: ChatGroup | null): string[] | undefined {
  if (incoming.currentUserPermissions?.length || Number(known?.id) !== Number(incoming.id)) {
    return incoming.currentUserPermissions;
  }
  return known?.currentUserPermissions;
}
