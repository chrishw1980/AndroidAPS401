package app.aaps.utils

import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * First-start consent dialog, ported from the legacy [android.app.Dialog] + WebView screen.
 * Accepting stores "is_first_start_aaps = false" through the caller.
 */
@Composable
fun PolicyDialog(onAccepted: () -> Unit) {
    val context = LocalContext.current
    var checked by remember { mutableStateOf(true) }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Checkbox(checked = checked, onCheckedChange = { checked = it })
                    Text(text = "同意以上条款", modifier = Modifier.weight(1f))
                    Button(onClick = {
                        if (!checked) {
                            Toast.makeText(context, "请先勾选同意", Toast.LENGTH_SHORT).show()
                        } else {
                            onAccepted()
                        }
                    }) {
                        Text(text = "授权同意")
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            loadDataWithBaseURL(null, htmlText, "text/html", "UTF-8", null)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(400.dp)
                )
            }
        }
    }
}

private val htmlText = """
<p><strong>旭映闭环服务知情书</strong></p>

<h1><strong>最终用户许可协议</strong></h1>

<p>不得用于制定医疗决定。在适用法律允许的范围内，对该程序不作任何保证。除非另有书面授权的版权所有者和/或其他方均按原样提供程序，不附带明示或暗示的任何形式的担保，包括但不限于对适销性和适用于特定用途的默示担保。对您的程序的质量和性能的完整风险。如果程序存在缺陷，您应承担所有必要维修，修理或更正的代价</p>

<p>我理解并同意</p>

<h1><strong>使用者知情同意书</strong></h1>

<p>尊敬的患者及家属:</p>

<p>您(或您的孩子)[后文中出现的“您”即指代“您(或您的孩子)”]将被邀请参加一项闭环服务。本知情同意书提供给您一些信息以帮助您决定您是否参加 此项闭环服务。参加这项研究完全是您自主的选择。本知情同意书将提供给您一些信息，请您仔细阅读，并慎重做出是否参加本项服务的决定。如有任何关于本项服务的疑问，您可以请您的医生或研究人员给予解释。您可以和家人及朋友讨论，以帮助您决定是否自愿参加此项闭环服务。您有权拒绝参加本服务，也可随时退出服务，且不会受到处罚，也不会失去您应有的权利。</p>

<p>为更好帮助您使用本软件控制血糖、提高生活质量，延缓及预防并发症发生和发展。在您使用本软件之前，本知情同意书将提供给您使用本软件的一些信息，请您仔细阅读，当您阅读完毕并确定，即视为您已确认了解本知情同意书的相关内容</p>

<h2><strong>[服务背景]</strong></h2>

<p>我国1型糖尿病发病率增长，且急慢性并发症高发，亟需发展有助于改善血糖控制的新技术。人工胰腺技术又称闭环系统，可根据血糖自动或半自动调整胰岛素泵输注的胰岛素剂量，从而尽可能将血糖控制在预设目标范围以内，能够极大地减轻患者自我管理的负担。我们研究团队前期已成功搭建基于AndroidAPS的DIY混合闭环人工胰腺(AndroidAPS-is-CGM)，该系统采用的动态血糖为雅培瞬感扫描式血糖监测系统(is-CGM)，血糖控制器为AndroidAPS胰岛素泵为丹纳RS泵，该系统为中文界面，连接稳定，易于掌握。我们团队前期已完成一项小规模自身前后对照试验，初步验证了AndroidAPS-is-CGM在成人1型糖尿病患者中使用的有效性及安全性。本项目总结前期数据，拟进一步比较AndroidAPS-is-CGM与传感器增强的胰岛素泵疗法(SAP)应用于中国1型糖尿病患者的疗效及安全性。</p>

<p>DIY混合闭环系统，是由1型糖尿病(T1DM)患者自主研发并开源，供全球糖尿病患者免费获取，未经任何监管机构认证批准也尚未进行严格开发测试的混合闭环技术，主要包括以下三种: OpenAPS，Loop及AndroidAPS。国外回顾性研究提示，在T1DM患者中，使用DIY混合闭环系统能够改善血糖，且使用安全，并提高生活质量。</p>

<p>混合闭环系统是一项新型胰岛素输注技术，其集合动态血糖监测系统、胰岛素泵及算法控制器，根据当前血糖目标血糖、进餐等信息，自动计算下一时刻胰岛素基础量并将其传送给胰岛素泵，实现胰岛素基础率的自动化调整;但餐前、纠正大剂量仍需手动输入。</p>

<h2><strong>[服务风险提示]</strong></h2>

<p>依照《执业医师法》《医疗事故处理条例》的有关规定，病人及家属享有知情权，现将DIY混合闭环系统使用过程中可能出现的医疗及设备风险、副作用、意外及注意事项告知予您:</p>

<p>1.患者需自行佩戴CGM(持续葡萄糖监测系统)。但无论何人操作，均在一定程度上存在以下风险，从而造成佩戴失败:</p>

<p>A.毛细血管破损而渗血</p>

<p>B. 传感器的探头软针刺入时已经发生弯折，未能非常好的直直的插入到皮下(组织间液)。</p>

<p>以上风险的发生与操作者的手法、经验和操作熟练程度无关，属随机发生。如果佩戴失败，需移除传感器，且传感器是一次性的，只能作废处理。相关风险和责任需由购买者自行承担。</p>

<p>2.CGM采集的是皮下组织间液(ISF)的葡萄糖水平。身体各部位葡萄糖水平有差异，用不同的方法测量也会带来不同的数值，且它们都有医学意义，毛细血糖(指尖血)反应即时血糖，静脉血糖一般用于病情诊断，而组织间液般都是连续监测，用来全面的反映血糖的波动情况以及控制水平。所以无论您佩戴那一品牌的动态血糖监测系统，它反应的是葡萄糖的全部变化，不能完全取代指尖血和静脉血血糖监测。而且，皮下组织间液、(指尖)末梢血，静脉血三者在同一时间血糖数据肯定是有不同的，三者的标本也是不同的，相对于指尖血及静脉血，组织间液中的葡萄糖水平是会滞后于血液中的葡萄糖水平。因为三者是存在时间差异的，不能说哪个更精准。动态血糖监测意义在于帮助患者了解血糖波动的趋势，而传统的指尖血只能显示某个时间点的葡萄糖水平，二者的意义是不同的。且餐后2小时这段时间内，血糖变化非常快，这个时候末梢血的血糖和组织间液的葡萄糖本身差别非常大，非常不适合将这两个标本做比对。</p>

<p>3.在佩戴传感器一两天内，由于探头上的酶需要和人体组织间液充分浸润，达到一个平衡，因此前几天数据往往较正常值偏低，这是正常现象。</p>

<p>4.口服水杨酸、高血脂的患者和腹透及血透的患者传感器的葡萄糖读数会偏移，偏移程度取决于佩戴者体内干扰物的质和量。这是正常现象，非产品质量问题。</p>

<p>5.组织间液中的葡萄糖水平，可用于糖尿病患者的自我管理，不能用于糖尿病的诊断和筛查，也不能作为治疗药物调整的依据。因此，需要患者配合医护人员提供必要信息，包括不限于生活习惯、病史、用药、化验等，并配合做营养和运动评估，定时扫描数据并上传，以确保糖尿病建康管理方案的正确有效。患者如未提供必要信息，或未能配合医护人员，则相应后果和责任需由购买者自行承担。</p>

<p>6.佩戴者在佩戴过程中需保护好传感器，不要拉拽传感器，防止硬物碰撞，导致传感器脱落或破损。如果传感器意外脱落和破损，需移除传感器，且传感器是一次性的，不能二次佩戴，只能作废处理。相关风险和责任需由佩戴者自行承担。</p>

<p>7.安装胰岛素泵管路时，可因穿刺引起局部的轻微疼痛，佩戴期间很少有严重的不适感。</p>

<p>8.长时间佩戴胰岛素泵可能会出现:注射部位红肿出血、癌痒、过敏、感染等。</p>

<p>9. 由于注射部位阻塞、注射部位出现硬结、管路存在气泡、管路折叠、管路脱离皮下组织、泵质量问题、胰岛素量不足或过量、自身操作有误等原因可能导致高、低血糖。</p>

<p>10. 长时间佩戴动态血糖监测系统可能会出现: 佩戴部位红肿、出血、癌痒、过敏、感染等。</p>

<p>11.动态血糖监测系统在出现高、低血糖时将发出报警，可能影响学习、工作。</p>

<p>12.动态血糖监测系统血糖数据与指尖血糖数据可能存在偏差。</p>

<p>13. DIY混合闭环系统糖尿病相关参数(基础率、碳水化合物系数、胰岛素敏感系数、胰岛素活性时间)与患者实际可能存在偏差。</p>

<p>13.DIY混合闭环系统糖尿病相关参数(基础率、碳水化合物系数、胰岛素敏感系数、胰岛素活性时间)与患者实际可能存在偏差。</p>

<p>14.使用DIY混合闭环系统可能导致连接使用的胰岛素泵、动态血糖监测系统出现故障。</p>

<p>15. DIY混合闭环系统自身可能出错:与胰岛素泵断开连接、与动态血糖监测系统断开连接、闭环手机故障等。</p>

<p>16. DIY混合闭环系统可能存在网络安全风险。</p>

<p>17.自身操作失误或其他原因可能导致DIY混合闭环系统血糖控制算法计算有误，导致胰岛素输注过多或不足进而导致高、低血糖。</p>

<p>18.其他无法预料的风险、副作用及意外。</p>

<p>19.您在本软件中涉及的个人资料均属保密，除非得到用户授权或法律规定，将严格保护可能识别您身份的隐私信息，部分数据脱敏后可能用于科学研究。为了促进科学研究的进展，我们可能会与其他研究机构或合作伙伴共享部分或全部的研究数据。在共享数据时，我们将采取措施保护您的个人身份信息不被泄露，并仅共享匿名化的数据。</p>

<p>20.使用本软件进行混合闭环治疗可能存在血糖数据或其他参数偏差、使用者算法计算有误导致胰岛素输注过多或不足进而导致高低血糖:混合闭环系统可能出错(如与胰岛素泵或动态血糖监测断开连接)。您可通过佩戴动态血糖监测系统时做好部位清洁与消毒、按时校准动态血糖监测系统及增加校准次数、设置高低血糖报警、远程分享数据给家人等方式减少或规避以上风险。您也可随时自行终止使用本设备。</p>

<p>21.胰岛素泵为临床上常用的胰岛素注射装置，其有一个埋在皮下的软管，如果处理不好，可能会形成打结或堵塞，这样会影响胰岛素的输注，从而引起高血糖。本项目建议定期更换管路，并通过监测患者血糖情况，评估是否存在堵管或者打结可能，及时发现问题。</p>

<p>22.由于代谢性疾病的特殊性和复杂性，患者本身的体质状况，心理状态及现有医疗水平条件的限制等，都存在可能发生各种意外风险。因本软件对常规诊疗无任何影响。故无相关的损害，亦不涉及相关补偿。</p>

<p>23. 本研究数据采集将通过Nightscout开源项目执行，为提供患者免费的远程血糖监护服务，并将患者的数行，为提供患者免费的远程血糖监护服务，并将患者的数据用于科学研究。Nightscout项目是一个DIY开源社区项目，旨在帮助糖尿病患者更好地管理血糖。使用Nightscout项目可能存在一定的风险，包括但不限于技术故障、数据传输中断等。我们将尽力提供技术支持和指导以减少这些风险的发生。同时，使用Nightscout项目也可能带来一些好处，如实时监测血糖、提供数据分析等。</p>

<h2><strong>[费用免除]</strong></h2>

<p>过程中会免除AndroidAPS血糖控制算法搭建指导、NightScout服务器的费用。胰岛素、胰岛素泵的耗材和其他常规检查项目是目前临床诊疗过程中经常实施的项目，因此，这些项目的费用将由您支付(如是医保支付范围可由医保支付)。对于您同时合并的其他疾病所需的治疗和检查，也将由您自行支付。</p>

<h2><strong>[信息安全]</strong></h2>

<p>如果您决定参加闭环服务，您参加闭环服务及在闭环服务的个人资料均属保密。您的样本将以服务编号数字而非您的姓名加以标识。可以识别您身份的信息将不会透露给服务人员以外的成员，除非获得您的许可。您的档案仅供研究人员查阅。</p>

<h2><strong>[同意声明]</strong></h2>

<p>我(或我的家属)已阅读了本知情同意书我(或我的家属)已享有充分知情权以及使用选择权我(或我的家属)有机会提问而且所有问题均已得到解答我(或我的家属)理解参加本项服务是自愿的。我(或我的家属)可以选择不参加本项服务，或者在任何时候通知研究者后退出而不会遭到歧视或报复，我的任何医疗待遇与权益不会因此而受到影响。如果我(或我的家属)需要其它治疗，或者我(或我的家属)没有遵守服务计划，或者发生了与研究相关的损伤或者有任何其它原因，研究医师可以终止我继续参与本项服务。</p>

<p>选择软件中的“同意”或“下一步”，意味着您已完整阅读了本知情同意书，即表示同意接受本合同约定的全部内容，该约定可以代替签章产生合同成立并生效的法律效果。</p>
    """
