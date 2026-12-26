import React from "react";
import { describeRolePermissions, formatGroupRoleLabel } from "../../utils/groupRoles";

interface RoleSummaryProps {
  currentUserRole?: string | null;
  permissions: string[];
}

/** The current user's role and what it lets them do, in plain language. */
function RoleSummary({ currentUserRole, permissions }: RoleSummaryProps) {
  const abilities = describeRolePermissions(currentUserRole, permissions);

  return (
    <div className="role-summary-wrapper group-details-card">
      <p className="group-details-muted">Your role</p>
      <p className="role-summary-role">{formatGroupRoleLabel(currentUserRole)}</p>
      {abilities.length ? (
        <ul>
          {abilities.map((ability) => (
            <li key={ability}>{ability}</li>
          ))}
        </ul>
      ) : null}
      {permissions.includes("MANAGE_ROLES") && !permissions.includes("TRANSFER_LEADERSHIP") ? (
        <p className="group-details-muted">Only the Leader can transfer leadership.</p>
      ) : null}
    </div>
  );
}

export default RoleSummary;
