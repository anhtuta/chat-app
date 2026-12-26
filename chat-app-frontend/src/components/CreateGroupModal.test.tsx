import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import CreateGroupModal from "./CreateGroupModal";
import { createGroup, getUsers } from "../services/api";

vi.mock("../services/api", () => ({ createGroup: vi.fn(), getUsers: vi.fn() }));

const onClose = vi.fn();
const onGroupCreated = vi.fn();

function type(label: string | RegExp, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } });
}

function person(name: RegExp) {
  return screen.getByRole("checkbox", { name });
}

function submitButton() {
  return screen.getByRole("button", { name: "Create group" });
}

beforeEach(async () => {
  vi.clearAllMocks();
  vi.mocked(getUsers).mockResolvedValue([
    { id: 1, username: "linh", fullname: "Linh Tran" },
    { id: 2, username: "minh", fullname: "Minh Pham" },
    { id: 3, username: "sara", fullname: null },
  ]);
  vi.mocked(createGroup).mockResolvedValue({ id: 9, name: "Release" });
  render(<CreateGroupModal onClose={onClose} onGroupCreated={onGroupCreated} />);
  await screen.findByText("Linh Tran");
});

describe("CreateGroupModal", () => {
  it("needs a name and at least one person", () => {
    expect(submitButton()).toBeDisabled();
    type("Group name", "Release");
    expect(submitButton()).toBeDisabled();
    fireEvent.click(person(/Linh Tran/));
    expect(submitButton()).toBeEnabled();
  });

  it("creates an unlimited group by default", async () => {
    type("Group name", " Release ");
    type(/Description/, " Ship it ");
    fireEvent.click(person(/Linh Tran/));
    fireEvent.click(submitButton());

    await waitFor(() => expect(onGroupCreated).toHaveBeenCalledWith({ id: 9, name: "Release" }));
    expect(createGroup).toHaveBeenCalledWith("Release", [1], "Ship it", null);
    expect(onClose).toHaveBeenCalled();
  });

  it("sends the limit once No limit is off", async () => {
    type("Group name", "Release");
    fireEvent.click(person(/Linh Tran/));
    fireEvent.click(screen.getByRole("checkbox", { name: "No limit" }));
    expect(submitButton()).toBeDisabled();
    type("Member limit", "5");
    fireEvent.click(submitButton());

    await waitFor(() => expect(createGroup).toHaveBeenCalledWith("Release", [1], undefined, 5));
  });

  it("blocks more people than the limit, counting the creator", () => {
    type("Group name", "Release");
    fireEvent.click(screen.getByRole("checkbox", { name: "No limit" }));
    type("Member limit", "2");
    fireEvent.click(person(/Linh Tran/));
    expect(submitButton()).toBeEnabled();
    fireEvent.click(person(/Minh Pham/));

    expect(screen.getByRole("alert")).toHaveTextContent("over the limit of 2");
    expect(submitButton()).toBeDisabled();
  });

  it("searches by name or username and keeps the selection", () => {
    fireEvent.click(person(/Linh Tran/));
    type("Add people", "SAR");

    expect(person(/sara/)).toBeInTheDocument();
    expect(screen.queryByRole("checkbox", { name: /Linh Tran/ })).toBeNull();
    expect(screen.getByRole("button", { name: "Remove Linh Tran" })).toBeInTheDocument();
  });

  it("says when nobody matches", () => {
    type("Add people", "zzz");
    expect(within(screen.getByRole("dialog")).getByRole("status")).toHaveTextContent("No people match “zzz”");
  });

  it("removes a person from their chip", () => {
    fireEvent.click(person(/Linh Tran/));
    fireEvent.click(screen.getByRole("button", { name: "Remove Linh Tran" }));

    expect(person(/Linh Tran/)).not.toBeChecked();
    expect(screen.getByText("0 selected")).toBeInTheDocument();
  });
});
