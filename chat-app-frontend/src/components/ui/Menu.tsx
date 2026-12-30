import React from "react";
import { Menu as BaseMenu } from "@base-ui/react/menu";
import { CheckIcon } from "lucide-react";
import { IconButton } from "./IconButton";
import { POPUP_CLASSES, POPUP_ITEM_CLASSES } from "./popupClasses";

interface MenuProps {
  /** Names both the button and the menu. */
  label: string;
  icon: React.ReactNode;
  disabled?: boolean;
  children: React.ReactNode;
}

/** An icon button that opens a menu. */
export function Menu({ label, icon, disabled, children }: MenuProps) {
  return (
    <BaseMenu.Root>
      <BaseMenu.Trigger disabled={disabled} render={<IconButton label={label} size="small" />}>
        {icon}
      </BaseMenu.Trigger>
      <BaseMenu.Portal>
        <BaseMenu.Positioner align="end" sideOffset={4} className="outline-none">
          <BaseMenu.Popup aria-label={label} className={`min-w-44 ${POPUP_CLASSES}`}>
            {children}
          </BaseMenu.Popup>
        </BaseMenu.Positioner>
      </BaseMenu.Portal>
    </BaseMenu.Root>
  );
}

interface MenuItemProps {
  onClick: () => void;
  isDangerous?: boolean;
  children: React.ReactNode;
}

export function MenuItem({ onClick, isDangerous = false, children }: MenuItemProps) {
  return (
    <BaseMenu.Item onClick={onClick} className={`${POPUP_ITEM_CLASSES} ${isDangerous ? "text-error" : ""}`}>
      {children}
    </BaseMenu.Item>
  );
}

interface MenuRadioGroupProps<Value extends string> {
  label: string;
  value: Value;
  onChange: (value: Value) => void;
  options: { value: Value; label: string }[];
}

/** A choice of one. Choosing closes the menu. */
export function MenuRadioGroup<Value extends string>({ label, value, onChange, options }: MenuRadioGroupProps<Value>) {
  return (
    <BaseMenu.Group>
      <BaseMenu.GroupLabel className="px-4 py-1 text-[11px] font-semibold tracking-[0.06em] text-text-muted uppercase">
        {label}
      </BaseMenu.GroupLabel>
      <BaseMenu.RadioGroup value={value} onValueChange={onChange}>
        {options.map((option) => (
          <BaseMenu.RadioItem key={option.value} value={option.value} closeOnClick className={POPUP_ITEM_CLASSES}>
            {option.label}
            <BaseMenu.RadioItemIndicator className="flex">
              <CheckIcon size={18} />
            </BaseMenu.RadioItemIndicator>
          </BaseMenu.RadioItem>
        ))}
      </BaseMenu.RadioGroup>
    </BaseMenu.Group>
  );
}

export function MenuSeparator() {
  return <BaseMenu.Separator className="my-1.5 h-px bg-border" />;
}
