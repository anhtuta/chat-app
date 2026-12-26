import React, { useMemo, useState } from "react";
import {
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogContentText,
  DialogTitle,
  Divider,
  IconButton,
  Menu,
  MenuItem,
  TextField,
} from "@mui/material";
import MoreVertIcon from "@mui/icons-material/MoreVert";
import CheckIcon from "@mui/icons-material/Check";
import { getAvatarTint } from "../../theme/avatarTints";
import InitialsAvatar from "../InitialsAvatar";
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
  const [menuAnchor, setMenuAnchor] = useState<HTMLElement | null>(null);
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

  /** Closes the menu, then opens the confirm dialog. */
  const openFromMenu = (openDialog: (open: boolean) => void) => {
    setMenuAnchor(null);
    openDialog(true);
  };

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
    setMenuAnchor(null);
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
      <div className="group-details-row">
        <InitialsAvatar name={displayName} tint={getAvatarTint(member.username)} shape="round" size={36} />
        <div className="group-details-row-text">
          <span className="group-details-row-name">
            {displayName}
            {isSelf ? " (you)" : ""}
          </span>
          <span
            className="group-details-muted"
            title={member.joinedAt ? `Joined ${formatAbsoluteTimeVi(member.joinedAt)}` : undefined}
          >
            @{member.username}
          </span>
        </div>
        <span className={`group-member-role ${memberRole.toLowerCase()}`}>{formatGroupRoleLabel(memberRole)}</span>
        {hasActions ? (
          <IconButton
            size="small"
            title={`Actions for ${displayName}`}
            aria-label={`Actions for ${displayName}`}
            aria-haspopup="menu"
            aria-expanded={Boolean(menuAnchor)}
            onClick={(event) => setMenuAnchor(event.currentTarget)}
            disabled={isBusy}
          >
            <MoreVertIcon fontSize="small" />
          </IconButton>
        ) : (
          <span className="group-member-no-actions" />
        )}
      </div>

      <Menu
        anchorEl={menuAnchor}
        open={Boolean(menuAnchor)}
        onClose={() => setMenuAnchor(null)}
        slotProps={{ list: { dense: true, "aria-label": `Actions for ${displayName}` } }}
      >
        {canManageRoles
          ? [
            <li key="label" className="group-member-menu-label" role="presentation">Set role</li>,
            ...assignableRoles.map((role) => (
              <MenuItem
                key={role}
                role="menuitemradio"
                aria-checked={role === memberRole}
                onClick={() => {
                  void handleRoleSelect(role);
                }}
              >
                {formatGroupRoleLabel(role)}
                {role === memberRole ? <CheckIcon fontSize="small" sx={{ ml: "auto" }} /> : null}
              </MenuItem>
            )),
            <Divider key="divider" />,
          ]
          : null}
        {canTransferLeadership ? (
          <MenuItem onClick={() => openFromMenu(setTransferConfirmOpen)}>Transfer leadership</MenuItem>
        ) : null}
        {canKick ? <MenuItem onClick={() => openFromMenu(setKickConfirmOpen)}>Kick out</MenuItem> : null}
        {canBan ? (
          <MenuItem className="group-member-menu-danger" onClick={() => openFromMenu(setBanConfirmOpen)}>
            Ban
          </MenuItem>
        ) : null}
      </Menu>

      <Dialog open={kickConfirmOpen} onClose={isKickingOut ? undefined : () => setKickConfirmOpen(false)}>
        <DialogTitle>Kick out member?</DialogTitle>
        <DialogContent>
          <DialogContentText>
            Kick out {displayName} (@{member.username}) from this group? They can rejoin later if invited
            or given a valid join link.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setKickConfirmOpen(false)} disabled={isKickingOut}>
            Cancel
          </Button>
          <Button onClick={handleConfirmKickOut} color="error" variant="contained" disabled={isKickingOut}>
            {isKickingOut ? "Kicking out..." : "Kick out"}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog
        open={banConfirmOpen}
        onClose={isBanning ? undefined : () => setBanConfirmOpen(false)}
        maxWidth="sm"
        fullWidth
      >
        <DialogTitle>Ban member?</DialogTitle>
        <DialogContent>
          <DialogContentText sx={{ mb: 2 }}>
            Ban {displayName} (@{member.username}) from this group? They will be removed and cannot rejoin
            until unbanned.
          </DialogContentText>
          <TextField
            fullWidth
            size="small"
            label="Reason (optional)"
            value={banReason}
            onChange={(event) => setBanReason(event.target.value)}
            disabled={isBanning}
            slotProps={{ htmlInput: { maxLength: 500 } }}
          />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setBanConfirmOpen(false)} disabled={isBanning}>
            Cancel
          </Button>
          <Button onClick={handleConfirmBan} color="error" variant="contained" disabled={isBanning}>
            {isBanning ? "Banning..." : "Ban"}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog
        open={transferConfirmOpen}
        onClose={isTransferring ? undefined : () => setTransferConfirmOpen(false)}
      >
        <DialogTitle>Transfer leadership?</DialogTitle>
        <DialogContent>
          <DialogContentText>
            Make {displayName} (@{member.username}) the new group leader? You will become a member and
            lose leadership permissions.
          </DialogContentText>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setTransferConfirmOpen(false)} disabled={isTransferring}>
            Cancel
          </Button>
          <Button
            onClick={handleConfirmTransfer}
            variant="contained"
            disabled={isTransferring}
          >
            {isTransferring ? "Transferring..." : "Transfer"}
          </Button>
        </DialogActions>
      </Dialog>
    </div>
  );
}

export default GroupMemberListItem;
