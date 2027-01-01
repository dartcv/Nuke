import { expect, test } from "vitest";
import { groupProblem } from "./GroupsEditor";

const group = (name: string, peers = ["wxid_alice"]) => ({ name, peers, picture: "" });

test("a group needs a name of its own and friends", () => {
  const others = [group("Climbing")];
  expect(groupProblem(group("Family"), others, 2)).toBeNull();
  expect(groupProblem(group("  "), others, 2)).toBe("web_groups_name_missing");
  expect(groupProblem(group("x".repeat(31)), others, 2)).toBe("web_groups_name_missing");
  expect(groupProblem(group(" Climbing "), others, 2)).toBe("web_groups_name_taken");
  expect(groupProblem(group("Family", []), others, 2)).toBe("web_groups_friends_missing");
  expect(groupProblem(group("Family", ["1", "2", "3"]), others, 2)).toBe("web_groups_friends_missing");
});
