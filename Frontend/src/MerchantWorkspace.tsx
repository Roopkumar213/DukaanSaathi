import { useAuth } from "./context/AuthContext";
import { AppProvider } from "./store";
import Workspace from "./Workspace";
export default function MerchantWorkspace() {
  const {user}=useAuth()
  return (
    <AppProvider>
      <Workspace key={JSON.stringify([user?.shopId,user?.id])} />
    </AppProvider>
  );
}
