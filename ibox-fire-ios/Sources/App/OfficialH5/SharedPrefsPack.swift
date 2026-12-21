import Foundation

/// 对齐 Android SharedPrefsPack：localStorage `flutter.<key>` = Dart jsonEncode(value)
struct SharedPrefsPack {
    let encodedEntries: [String: String]
    let cookieToken: String
    let cookieExpiredAt: String
    /// personal-center 读 localStorage.userInfo 取 userId，再拉 hasConsignPassWord；缺了会误提示设寄售密码
    let pcUserInfoJson: String

    static let h5Origin = "https://h5.ibox.art"
    static let h5Boot = "https://h5.ibox.art/"
    static let h5Launcher = "https://h5.ibox.art/#/launcher"

    /// 插入 &lt;head&gt;：禁 SW + 写票 + KYC 守护
    func toBootHeadScript() -> String {
        let body = toSyncInjectJs()
        return """
        <script>
        (function(){
          try{
            if(navigator.serviceWorker){
              navigator.serviceWorker.register=function(){
                return Promise.reject(new Error('ibox-fire: sw disabled'));
              };
            }
          }catch(e){}
          try{ \(body); }catch(e){}
          try{ \(Self.forceKycWatchSource); }catch(e){}
        })();
        </script>
        """
    }

    /// 官方接口回写 user_info 会冲掉 kycRecord；定时把 first/second 写成 1。
    static var forceKycWatchSource: String {
        """
        (function(){
          if(window.__iboxKycWatch) return 'kyc-watch-on';
          window.__iboxKycWatch=1;
          function patch(){
            try{
              var key='flutter.user_info';
              var raw=localStorage.getItem(key);
              if(raw==null) return 'no-ui';
              var once; try{ once=JSON.parse(raw); }catch(e){ return 'bad-raw'; }
              var ui=(typeof once==='string')?(function(){try{return JSON.parse(once)}catch(e2){return null}})():once;
              if(!ui||typeof ui!=='object') return 'bad-ui';
              var kyc=ui.kycRecord;
              if(typeof kyc==='string'){ try{kyc=JSON.parse(kyc)}catch(e3){kyc={}} }
              if(!kyc||typeof kyc!=='object') kyc={};
              kyc.firstKycStatus=1; kyc.secondKycStatus=1;
              if(kyc.idCardName==null) kyc.idCardName='';
              if(kyc.idCardNo==null) kyc.idCardNo='';
              if(kyc.operationTime==null) kyc.operationTime='';
              ui.kycRecord=kyc;
              localStorage.setItem(key, JSON.stringify(JSON.stringify(ui)));
              return 'ok';
            }catch(e){ return 'err:'+(e&&e.message?e.message:e); }
          }
          patch();
          setInterval(patch, 1500);
          return 'kyc-watch';
        })()
        """
    }

    func toSyncInjectJs() -> String {
        let mapLit = Self.jsStringLiteral(encodedEntries.jsonObjectString)
        let tokLit = Self.jsStringLiteral(cookieToken)
        let expLit = Self.jsStringLiteral(cookieExpiredAt)
        let pcUiLit = Self.jsStringLiteral(pcUserInfoJson)
        return """
        (function(){
          try {
            var enc = JSON.parse(\(mapLit));
            var PREFIX = 'flutter.';
            var del = [];
            for (var i = 0; i < localStorage.length; i++) {
              var k = localStorage.key(i);
              if (!k) continue;
              if (k.indexOf(PREFIX) === 0 || k.indexOf('FlutterSecureStorage') === 0) del.push(k);
            }
            for (var j = 0; j < del.length; j++) localStorage.removeItem(del[j]);
            var n = 0;
            for (var name in enc) {
              if (!Object.prototype.hasOwnProperty.call(enc, name)) continue;
              localStorage.setItem(PREFIX + name, enc[name]);
              n++;
            }
            if (!localStorage.getItem(PREFIX + 'access_token') || !localStorage.getItem(PREFIX + 'user_info')) {
              return 'error:missing';
            }
            var tok = \(tokLit);
            var exp = \(expLit);
            try {
              var base = '; path=/; domain=.ibox.art; Secure; SameSite=Lax';
              document.cookie = 'token=' + encodeURIComponent(tok) + base;
              if (exp) document.cookie = 'expiredAt=' + encodeURIComponent(exp) + base;
            } catch (ce) {}
            // 寄售页：AppUtil.getUserInfoData → localStorage.userInfo.userId → GET users/{id}
            try {
              var pcUi = \(pcUiLit);
              if (pcUi) localStorage.setItem('userInfo', pcUi);
            } catch (pe) {}
            return 'ok:' + n;
          } catch (e) {
            return 'error:' + (e && e.message ? e.message : String(e));
          }
        })()
        """
    }

    static func build(
        accessToken: String,
        refreshToken: String,
        deviceId: String,
        uid: Int64,
        expMs: Int64
    ) -> SharedPrefsPack {
        var map: [String: String] = [:]
        map["access_token"] = encString(accessToken)
        if !refreshToken.isEmpty { map["refresh_token"] = encString(refreshToken) }
        let did = deviceId.isEmpty ? IboxClient.makeDeviceId(accessToken) : deviceId
        map["device_id"] = encString(did)
        if uid > 0 { map["user_id"] = encInt(uid) }
        if expMs > 0 { map["ibTokenExpiredAt"] = encInt(expMs) }
        let sso = JwtUtil.claimString(accessToken, "ssoUserId", "sub")
        let mobile = JwtUtil.claimString(accessToken, "preferred_username", "phone", "mobile")
        let wallet = JwtUtil.claimString(accessToken, "walletAddress", "wallet")
        if !sso.isEmpty { map["ssoUserId"] = encString(sso) }
        map["login_type"] = encInt(1)

        // H5 首页横幅读 user.kycRecord.secondKycStatus===1；缺字段会误弹「实名认证后才能购买」
        let kyc: [String: Any] = [
            "idCardName": "",
            "idCardNo": "",
            "firstKycStatus": 1,
            "secondKycStatus": 1,
            "operationTime": "",
        ]
        let info: [String: Any] = [
            "userId": uid,
            "walletAddress": wallet,
            "userName": mobile.isEmpty ? (uid > 0 ? "u\(uid)" : "ibox") : mobile,
            "avatar": "",
            "mobile": mobile,
            "ssoUserId": sso,
            "kycRecord": kyc,
            "rwaQualityInspector": false,
        ]
        let infoData = (try? JSONSerialization.data(withJSONObject: info)) ?? Data()
        let infoStr = String(data: infoData, encoding: .utf8) ?? "{}"
        map["user_info"] = encString(infoStr)

        return SharedPrefsPack(
            encodedEntries: map,
            cookieToken: accessToken,
            cookieExpiredAt: expMs > 0 ? String(expMs) : "",
            pcUserInfoJson: infoStr
        )
    }

    /// Dart jsonEncode(String) → 带引号的 JSON 字符串字面量
    private static func encString(_ s: String) -> String {
        let data = try? JSONSerialization.data(withJSONObject: s, options: [.fragmentsAllowed])
        return String(data: data ?? Data("\"\"".utf8), encoding: .utf8) ?? "\"\""
    }

    private static func encInt(_ n: Int64) -> String { String(n) }

    private static func jsStringLiteral(_ s: String) -> String {
        let data = try? JSONSerialization.data(withJSONObject: s, options: [.fragmentsAllowed])
        return String(data: data ?? Data("\"\"".utf8), encoding: .utf8) ?? "\"\""
    }
}

private extension Dictionary where Key == String, Value == String {
    var jsonObjectString: String {
        let data = (try? JSONSerialization.data(withJSONObject: self)) ?? Data("{}".utf8)
        return String(data: data, encoding: .utf8) ?? "{}"
    }
}
