import React, { useCallback, useLayoutEffect, useRef, useState } from "react";
import type { ChatGroup } from "../../types/groups";
import SidebarGroupItem, { type ChatRouteId } from "./SidebarGroupItem";
import SidebarSearch from "./SidebarSearch";

interface SidebarGroupListProps {
  groups: ChatGroup[];
  currentChatId: ChatRouteId;
  username?: string | null;
  onChatSelect: (chatId: ChatRouteId) => void;
  onJoinGroupClick: () => void;
}

/** The searchable chat list. Owns the search text so that typing re-renders only the list. */
function SidebarGroupList({
  groups,
  currentChatId,
  username,
  onChatSelect,
  onJoinGroupClick,
}: SidebarGroupListProps) {
  const [query, setQuery] = useState("");
  const itemRefs = useRef(new Map<string, HTMLElement>());
  const prevPositions = useRef<Map<string, DOMRect> | null>(null);
  const prevGroups = useRef(groups);
  const onChatSelectRef = useRef(onChatSelect);

  useLayoutEffect(() => {
    onChatSelectRef.current = onChatSelect;
  }, [onChatSelect]);

  const handleSelect = useCallback((chatId: ChatRouteId) => onChatSelectRef.current(chatId), []);
  const registerRow = useCallback((id: ChatRouteId, element: HTMLElement | null) => {
    if (element) itemRefs.current.set(String(id), element);
    else itemRefs.current.delete(String(id));
  }, []);

  // FLIP animation: measure previous and new positions and animate translateY.
  // Filtering also moves rows, but only a change to the groups animates them.
  useLayoutEffect(() => {
    const newPositions = new Map<string, DOMRect>();
    itemRefs.current.forEach((el, id) => newPositions.set(id, el.getBoundingClientRect()));

    const prev = prevPositions.current;
    if (prev && prevGroups.current !== groups) {
      groups.forEach((group) => {
        const id = String(group.id);
        const el = itemRefs.current.get(id);
        const prevRect = prev.get(id);
        const newRect = newPositions.get(id);
        if (el && prevRect && newRect) {
          const deltaY = prevRect.top - newRect.top;
          if (deltaY) {
            // apply inverse transform to start at previous position
            el.style.transition = "none";
            el.style.transform = `translateY(${deltaY}px)`;
            // then animate to natural position
            requestAnimationFrame(() => {
              el.style.transition = "transform 300ms cubic-bezier(.2,.8,.2,1)";
              el.style.transform = "";
            });
            const cleanup = () => {
              el.style.transition = "";
              el.style.transform = "";
              el.removeEventListener("transitionend", cleanup);
            };
            el.addEventListener("transitionend", cleanup);
          }
        }
      });
    }

    // store positions for next render
    prevPositions.current = newPositions;
    prevGroups.current = groups;
  }, [groups, query]);

  const search = query.trim().toLowerCase();
  const matches = (name: string) => name.toLowerCase().includes(search);
  const isPublicVisible = matches("Public Chat");
  const visibleGroups = groups.filter((group) => matches(group.name));

  return (
    <div className="sidebar-group-list-wrapper flex min-h-0 flex-1 flex-col">
      <SidebarSearch value={query} onChange={setQuery} />
      {/* sidebar-group-list has no styles; the e2e tests look for it. */}
      <nav
        className="sidebar-group-list flex min-h-0 flex-1 flex-col gap-0.5 overflow-x-hidden overflow-y-auto px-2"
        aria-label="Chats"
      >
        {isPublicVisible ? (
          <SidebarGroupItem
            id="public"
            name="Public Chat"
            preview="Everyone"
            unreadCount={0}
            selected={currentChatId === "public"}
            onSelect={handleSelect}
            registerRow={registerRow}
          />
        ) : null}
        {visibleGroups.map((group) => (
          <SidebarGroupItem
            key={group.id}
            id={group.id}
            name={group.name}
            preview={getPreview(group, username)}
            latestMessageAt={group.latestMessageAt}
            unreadCount={Number(group.unreadCount || 0)}
            selected={currentChatId === group.id}
            onSelect={handleSelect}
            registerRow={registerRow}
          />
        ))}
        {!isPublicVisible && visibleGroups.length === 0 ? (
          <div className="flex flex-col gap-1 px-3 py-2 text-[13px] wrap-anywhere text-text-muted" role="status">
            <strong className="text-sm/normal text-text-primary">No chats match “{query.trim()}”</strong>
            <span>
              Check the spelling, or{" "}
              <button
                type="button"
                onClick={onJoinGroupClick}
                className="cursor-pointer border-0 bg-transparent font-sans text-[length:inherit] text-link underline outline-link focus-visible:outline-2"
              >
                join a group with a link
              </button>
              .
            </span>
          </div>
        ) : null}
      </nav>
    </div>
  );
}

export default SidebarGroupList;

function getPreview(group: ChatGroup, username?: string | null): string {
  if (!group.latestMessage) {
    return "No messages yet";
  }
  const sender = username && group.latestMessageSender === username ? "You" : group.latestMessageSender;
  return `${sender}: ${group.latestMessage}`;
}
