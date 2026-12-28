import React from "react";
import { Tabs as BaseTabs } from "@base-ui/react/tabs";

interface TabsProps<Value extends string> {
  value: Value;
  onChange: (value: Value) => void;
  children: React.ReactNode;
}

/** Fills its flex parent. Holds one TabList and a TabPanel for each tab. */
export function Tabs<Value extends string>({ value, onChange, children }: TabsProps<Value>) {
  return (
    <BaseTabs.Root value={value} onValueChange={onChange} className="flex min-h-0 flex-1 flex-col">
      {children}
    </BaseTabs.Root>
  );
}

interface TabListProps {
  label: string;
  tabs: { value: string; label: string }[];
}

export function TabList({ label, tabs }: TabListProps) {
  return (
    <BaseTabs.List aria-label={label} className="relative flex shrink-0 gap-5 border-b border-border px-5">
      {tabs.map((tab) => (
        <BaseTabs.Tab
          key={tab.value}
          value={tab.value}
          className="cursor-pointer border-0 bg-transparent px-0.5 py-3.5 font-sans text-sm font-semibold text-text-secondary -outline-offset-2 outline-link hover:text-text-primary focus-visible:outline-2 data-active:text-text-primary"
        >
          {tab.label}
        </BaseTabs.Tab>
      ))}
      <BaseTabs.Indicator className="absolute bottom-0 left-0 h-0.5 w-(--active-tab-width) translate-x-(--active-tab-left) bg-primary transition-[translate,width] duration-200" />
    </BaseTabs.List>
  );
}

interface TabPanelProps {
  value: string;
  children: React.ReactNode;
}

/** Stays mounted while another tab is open, so its state is kept. */
export function TabPanel({ value, children }: TabPanelProps) {
  return (
    <BaseTabs.Panel
      value={value}
      keepMounted
      className="min-h-0 flex-1 overflow-y-auto p-5 -outline-offset-2 outline-link focus-visible:outline-2"
    >
      {children}
    </BaseTabs.Panel>
  );
}
