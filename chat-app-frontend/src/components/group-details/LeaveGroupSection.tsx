import React, { useState } from "react";
import { LogOutIcon } from "lucide-react";
import { getGroupMembers, leaveGroup } from "../../services/api";
import { GROUP_ROLES } from "../../constant/groupRoles";
import { normalizeGroupRole } from "../../utils/groupRoles";
import { Button } from "../ui/Button";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { HelpText } from "../ui/HelpText";
import { Spinner } from "../ui/Spinner";

interface LeaveGroupSectionProps {
  groupId: number | string;
  groupName?: string | null;
  currentUserRole?: string | null;
  disabled?: boolean;
  onLeft: () => void;
}

function LeaveGroupSection({
  groupId,
  groupName,
  currentUserRole,
  disabled = false,
  onLeft,
}: LeaveGroupSectionProps) {
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [isCheckingConstraints, setIsCheckingConstraints] = useState(false);
  const [isLeaving, setIsLeaving] = useState(false);
  const [memberCount, setMemberCount] = useState<number | null>(null);
  const [error, setError] = useState("");

  const isLeader = normalizeGroupRole(currentUserRole) === GROUP_ROLES.LEADER;
  const mustTransferFirst = isLeader && memberCount !== null && memberCount > 1;
  const isLastMember = memberCount !== null && memberCount <= 1;
  const canConfirmLeave = !isCheckingConstraints && !mustTransferFirst && (!isLeader || memberCount !== null);
  const displayGroupName = groupName?.trim() || "this group";

  const openConfirm = async () => {
    setConfirmOpen(true);
    setError("");
    setMemberCount(null);

    if (!isLeader) {
      return;
    }

    setIsCheckingConstraints(true);
    try {
      const page = await getGroupMembers(groupId, { page: 0, size: 1 });
      setMemberCount(page.totalElements ?? 0);
    } catch (checkError: unknown) {
      console.error("Error checking leave constraints:", checkError);
      setError(toErrorMessage(checkError, "Failed to check whether you can leave"));
    } finally {
      setIsCheckingConstraints(false);
    }
  };

  const closeConfirm = () => {
    if (isLeaving || isCheckingConstraints) {
      return;
    }
    setConfirmOpen(false);
    setError("");
    setMemberCount(null);
  };

  const handleConfirmLeave = async () => {
    if (mustTransferFirst) {
      return;
    }

    setIsLeaving(true);
    setError("");
    try {
      await leaveGroup(groupId);
      setConfirmOpen(false);
      onLeft();
    } catch (leaveError: unknown) {
      console.error("Error leaving group:", leaveError);
      setError(toErrorMessage(leaveError, "Failed to leave group"));
    } finally {
      setIsLeaving(false);
    }
  };

  let confirmLabel = isLastMember ? "Leave and archive" : "Leave";
  if (isLeaving) {
    confirmLabel = "Leaving...";
  }

  let message = `Leave ${displayGroupName}? You can rejoin later only if invited or given a valid join link.`;
  if (mustTransferFirst) {
    message = `You are the leader of ${displayGroupName} and other members are still here. Transfer leadership to someone else before leaving.`;
  } else if (isLastMember) {
    message = `You are the last member of ${displayGroupName}. Leaving will archive the group.`;
  }

  return (
    <div className="leave-group-section-wrapper rounded-[14px] border border-error/35 p-4">
      <p className="mb-1 text-sm/[17px] font-semibold">Leave group</p>
      <HelpText>
        You'll lose access until someone adds you again
        {isLeader ? ". Leaders must transfer leadership first unless they are the last member." : "."}
      </HelpText>
      <div className="mt-3">
        <Button
          tone="danger"
          variant="outlined"
          onClick={() => {
            void openConfirm();
          }}
          disabled={disabled || isLeaving}
          title="Leave group"
        >
          <LogOutIcon size={18} />
          Leave group
        </Button>
      </div>

      <ConfirmDialog
        open={confirmOpen}
        title="Leave group?"
        confirmLabel={confirmLabel}
        onConfirm={canConfirmLeave ? handleConfirmLeave : undefined}
        onClose={closeConfirm}
        isBusy={isLeaving || isCheckingConstraints}
        isDangerous
        error={error}
      >
        {isCheckingConstraints ? <Spinner isCentered /> : <p>{message}</p>}
      </ConfirmDialog>
    </div>
  );
}

function toErrorMessage(error: unknown, fallbackMessage: string): string {
  return error instanceof Error ? error.message : fallbackMessage;
}

export default LeaveGroupSection;
