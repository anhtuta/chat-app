import React from "react";
import { Select as BaseSelect } from "@base-ui/react/select";
import { CheckIcon, ChevronDownIcon } from "lucide-react";
import { POPUP_CLASSES, POPUP_ITEM_CLASSES } from "./popupClasses";

interface SelectProps<Value extends string> {
  label: string;
  value: Value;
  onChange: (value: Value) => void;
  options: { value: Value; label: string }[];
  disabled?: boolean;
}

export function Select<Value extends string>({ label, value, onChange, options, disabled }: SelectProps<Value>) {
  return (
    <BaseSelect.Root
      items={options}
      value={value}
      onValueChange={(next) => {
        if (next !== null) {
          onChange(next);
        }
      }}
      disabled={disabled}
    >
      <BaseSelect.Label className="mb-1.5 text-sm/[17px] font-semibold">{label}</BaseSelect.Label>
      <BaseSelect.Trigger className="flex h-11 w-full cursor-pointer items-center justify-between gap-3 rounded-control border border-border bg-surface-soft px-3.5 font-sans text-base text-text-primary outline-none not-disabled:hover:border-border-strong focus-visible:border-primary focus-visible:ring-3 focus-visible:ring-focus-ring disabled:cursor-default disabled:text-text-muted">
        <BaseSelect.Value />
        <BaseSelect.Icon className="flex text-text-secondary">
          <ChevronDownIcon size={18} />
        </BaseSelect.Icon>
      </BaseSelect.Trigger>
      <BaseSelect.Portal>
        <BaseSelect.Positioner sideOffset={4} alignItemWithTrigger={false} className="outline-none">
          <BaseSelect.Popup className={`min-w-(--anchor-width) ${POPUP_CLASSES}`}>
            <BaseSelect.List>
              {options.map((option) => (
                <BaseSelect.Item key={option.value} value={option.value} className={POPUP_ITEM_CLASSES}>
                  <BaseSelect.ItemText>{option.label}</BaseSelect.ItemText>
                  <BaseSelect.ItemIndicator className="flex">
                    <CheckIcon size={18} />
                  </BaseSelect.ItemIndicator>
                </BaseSelect.Item>
              ))}
            </BaseSelect.List>
          </BaseSelect.Popup>
        </BaseSelect.Positioner>
      </BaseSelect.Portal>
    </BaseSelect.Root>
  );
}
