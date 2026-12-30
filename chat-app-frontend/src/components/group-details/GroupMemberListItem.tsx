import React, { useMemo, useState } from "react";
import { EllipsisVerticalIcon } from "lucide-react";
import type { GroupMember, GroupRole } from "../../types/groups";
import {
  canPreviewManageTarget,
  formatGroupRoleLabel,
  getAssignableGroupRoles,
  normalizeGroupRole,
} from "../../utils/groupRoles";
import { formatAbsoluteTimeVi } from "../../utils/dateUtils";
import {
  banGroupMember,
  kickGroupMember,
  transferGroupLeadership,
  updateGroupMemberRole,
} from "../../services/api";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { Menu, MenuItem, MenuRadioGroup, MenuSeparator } from "../ui/Menu";
import { TextField } from "../ui/TextField";
import PersonRow from "./PersonRow";

const ROLE_CLASSES: Record<GroupRole, string> = {
  LEADER: "bg-primary text-on-primary",
  CO_LEADER: "bg-selection-bg text-on-selection",
  ELDER: "bg-selection-bg text-on-selection",
  MEMBER: "bg-surface-soft text-text-secondary",
};

interface GroupMemberListItemProps {
  groupId: number | string;
  member: GroupMember;
  currentUsername?: string | null;
  currentUserRole?: string | null;
  currentUserPermissions?: string[];
  onMemberKickedOut?: (userId: number) => void;
  onMemberBanned?: (userId: number) => void;
  onMemberRoleUpdated?: (member: GroupMember) => void;
  onLeadershipTransferred?: (newLeaderUserId: number) => void;
  onError?: (message: string) => void;
}

function GroupMemberListItem({
  groupId,
  member,
  currentUsername,
  currentUserRole,
  currentUserPermissions = [],
  onMemberKickedOut,
  onMemberBanned,
  onMemberRoleUpdated,
  onLeadershipTransferred,
  onError,
}: GroupMemberListItemProps) {
  const [kickConfirmOpen, setKickConfirmOpen] = useState(false);
  const [banConfirmOpen, setBanConfirmOpen] = useState(false);
  const [transferConfirmOpen, setTransferConfirmOpen] = useState(false);
  const [banReason, setBanReason] = useState("");
  const [isKickingOut, setIsKickingOut] = useState(false);
  const [isBanning, setIsBanning] = useState(false);
  const [isUpdatingRole, setIsUpdatingRole] = useState(false);
  const [isTransferring, setIsTransferring] = useState(false);

  const isSelf = Boolean(currentUsername && member.username === currentUsername);
  const memberRole = normalizeGroupRole(member.role);
  const canKick = canPreviewManageTarget({
    actorUsername: currentUsername,
    actorRole: currentUserRole,
    actorPermissions: currentUserPermissions,
    targetUsername: member.username,
    targetRole: member.role,
    requiredPermission: "KICK_MEMBERS",
  });
  const canBan = canPreviewManageTarget({
    actorUsername: currentUsername,
    actorRole: currentUserRole,
    actorPermissions: currentUserPermissions,
    targetUsername: member.username,
    targetRole: member.role,
    requiredPermission: "BAN_MEMBERS",
  });
  const canManageRoles = canPreviewManageTarget({
    actorUsername: currentUsername,
    actorRole: currentUserRole,
    actorPermissions: currentUserPermissions,
    targetUsername: member.username,
    targetRole: member.role,
    requiredPermission: "MANAGE_ROLES",
  });
  const canTransferLeadership =
    currentUserPermissions.includes("TRANSFER_LEADERSHIP") && !isSelf;
  const displayName = member.fullname?.trim() || member.username;
  const assignableRoles = useMemo(
    () => getAssignableGroupRoles(currentUserRole),
    [currentUserRole],
  );
  const hasActions = canKick || canBan || canManageRoles || canTransferLeadership;
  const isBusy = isKickingOut || isBanning || isUpdatingRole || isTransferring;

  const handleConfirmKickOut = async () => {
    setIsKickingOut(true);
    try {
      await kickGroupMember(groupId, member.userId);
      setKickConfirmOpen(false);
      onMemberKickedOut?.(member.userId);
    } catch (kickOutError: unknown) {
      console.error("Error kicking out group member:", kickOutError);
      onError?.(kickOutError instanceof Error ? kickOutError.message : "Failed to kick out group member");
    } finally {
      setIsKickingOut(false);
    }
  };

  const handleConfirmBan = async () => {
    setIsBanning(true);
    try {
      await banGroupMember(groupId, member.userId, banReason);
      setBanConfirmOpen(false);
      setBanReason("");
      onMemberBanned?.(member.userId);
    } catch (banError: unknown) {
      console.error("Error banning group member:", banError);
      onError?.(banError instanceof Error ? banError.message : "Failed to ban group member");
    } finally {
      setIsBanning(false);
    }
  };

  const handleRoleSelect = async (role: GroupRole) => {
    if (role === memberRole) {
      return;
    }

    setIsUpdatingRole(true);
    try {
      const updatedMember = await updateGroupMemberRole(groupId, member.userId, role);
      onMemberRoleUpdated?.(updatedMember);
    } catch (roleError: unknown) {
      console.error("Error updating member role:", roleError);
      onError?.(roleError instanceof Error ? roleError.message : "Failed to update member role");
    } finally {
      setIsUpdatingRole(false);
    }
  };

  const handleConfirmTransfer = async () => {
    setIsTransferring(true);
    try {
      await transferGroupLeadership(groupId, member.userId);
      setTransferConfirmOpen(false);
      onLeadershipTransferred?.(member.userId);
    } catch (transferError: unknown) {
      console.error("Error transferring leadership:", transferError);
      onError?.(
        transferError instanceof Error ? transferError.message : "Failed to transfer leadership",
      );
    } finally {
      setIsTransferring(false);
    }
  };

  return (
    <div className="group-member-list-item-wrapper">
      <PersonRow
        username={member.username}
        displayName={displayName}
        nameSuffix={isSelf ? " (you)" : ""}
        usernameTitle={member.joinedAt ? `Joined ${formatAbsoluteTimeVi(member.joinedAt)}` : undefined}
      >
        <span className={`shrink-0 rounded-xl px-2.5 py-1 text-xs/[15px] font-semibold ${ROLE_CLASSES[memberRole]}`}>
          {formatGroupRoleLabel(memberRole)}
        </span>
        {hasActions ? (
          <Menu label={`Actions for ${displayName}`} icon={<EllipsisVerticalIcon size={20} />} disabled={isBusy}>
            {canManageRoles ? (
              <>
                <MenuRadioGroup
                  label="Set role"
                  value={memberRole}
                  onChange={(role) => {
                    void handleRoleSelect(role);
                  }}
                  options={assignableRoles.map((role) => ({ value: role, label: formatGroupRoleLabel(role) }))}
                />
                <MenuSeparator />
              </>
            ) : null}
            {canTransferLeadership ? (
              <MenuItem onClick={() => setTransferConfirmOpen(true)}>Transfer leadership</MenuItem>
            ) : null}
            {canKick ? <MenuItem onClick={() => setKickConfirmOpen(true)}>Kick out</MenuItem> : null}
            {canBan ? (
              <MenuItem isDangerous onClick={() => setBanConfirmOpen(true)}>
                Ban
              </MenuItem>
            ) : null}
          </Menu>
        ) : (
          // As wide as the menu button, so the roles line up.
          <span className="w-7.5 shrink-0" />
        )}
      </PersonRow>

      <ConfirmDialog
        open={kickConfirmOpen}
        title="Kick out member?"
        confirmLabel={isKickingOut ? "Kicking out..." : "Kick out"}
        onConfirm={handleConfirmKickOut}
        onClose={() => setKickConfirmOpen(false)}
        isBusy={isKickingOut}
        isDangerous
      >
        <p>
          Kick out {displayName} (@{member.username}) from this group? They can rejoin later if invited or given a valid
          join link.
        </p>
      </ConfirmDialog>

      <ConfirmDialog
        open={banConfirmOpen}
        title="Ban member?"
        confirmLabel={isBanning ? "Banning..." : "Ban"}
        onConfirm={handleConfirmBan}
        onClose={() => setBanConfirmOpen(false)}
        isBusy={isBanning}
        isDangerous
      >
        <p>
          Ban {displayName} (@{member.username}) from this group? They will be removed and cannot rejoin until unbanned.
        </p>
        <TextField
          label="Reason"
          isOptional
          value={banReason}
          onChange={setBanReason}
          disabled={isBanning}
          maxLength={500}
        />
      </ConfirmDialog>

      <ConfirmDialog
        open={transferConfirmOpen}
        title="Transfer leadership?"
        confirmLabel={isTransferring ? "Transferring..." : "Transfer"}
        onConfirm={handleConfirmTransfer}
        onClose={() => setTransferConfirmOpen(false)}
        isBusy={isTransferring}
      >
        <p>
          Make {displayName} (@{member.username}) the new group leader? You will become a member and lose leadership
          permissions.
        </p>
      </ConfirmDialog>
    </div>
  );
}

export default GroupMemberListItem;
