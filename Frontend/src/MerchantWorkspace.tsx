import { AppProvider } from "./store";
import Workspace from "./Workspace";
export default function MerchantWorkspace() {
  return (
    <AppProvider>
      <Workspace />
    </AppProvider>
  );
}
