import React from "react";
import { describeRolePermissions, formatGroupRoleLabel } from "../../utils/groupRoles";
import { HelpText } from "../ui/HelpText";

interface RoleSummaryProps {
  currentUserRole?: string | null;
  permissions: string[];
}

/** The current user's role and what it lets them do, in plain language. */
function RoleSummary({ currentUserRole, permissions }: RoleSummaryProps) {
  const abilities = describeRolePermissions(currentUserRole, permissions);

  return (
    <div className="role-summary-wrapper rounded-[14px] border border-border bg-surface-sidebar p-4">
      <HelpText>Your role</HelpText>
      {/* role-summary-role has no styles: the e2e tests look for it. */}
      <p className="role-summary-role text-base/[19px] font-bold">{formatGroupRoleLabel(currentUserRole)}</p>
      {abilities.length ? (
        <ul className="my-2.5 list-disc pl-4.5 text-sm/[1.7] text-text-secondary">
          {abilities.map((ability) => (
            <li key={ability}>{ability}</li>
          ))}
        </ul>
      ) : null}
      {permissions.includes("MANAGE_ROLES") && !permissions.includes("TRANSFER_LEADERSHIP") ? (
        <HelpText>Only the Leader can transfer leadership.</HelpText>
      ) : null}
    </div>
  );
}

export default RoleSummary;
